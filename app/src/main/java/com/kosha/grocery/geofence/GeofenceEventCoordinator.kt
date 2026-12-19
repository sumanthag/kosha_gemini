package com.kosha.grocery.geofence

import android.content.Context
import android.location.Location
import com.kosha.grocery.data.preferences.DetectionMode
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.repository.GroceryRepository
import com.kosha.grocery.diagnostics.DiagnosticLogger
import java.util.Locale

class GeofenceEventCoordinator(
    private val context: Context,
    private val groceryRepository: GroceryRepository,
    private val preferencesRepository: HomePreferencesRepository,
    private val notificationManager: ReminderNotificationManager,
    private val geofenceManager: HomeGeofenceManager,
    private val diagnosticLogger: DiagnosticLogger
) {
    companion object {
        private const val SNOOZE_FOUR_HOURS_MS = 4 * 60 * 60 * 1000L
        const val REAL_RETURN_SETTLE_SECONDS = 90L
        const val REAL_WRAPUP_CLEAR_SECONDS = 60L
        private const val SIM_RETURN_SETTLE_SECONDS = 3L
        private const val SIM_WRAPUP_CLEAR_SECONDS = 5L
    }

    suspend fun handleLeaveHome(
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence",
        detail: String = ""
    ): String {
        val unchecked = groceryRepository.getUncheckedItems()
        val config = preferencesRepository.getHomeConfig()
        val now = System.currentTimeMillis()
        val beforeSession = preferencesRepository.getReminderSession()

        // Leaving home cancels any lingering "welcome back" return timers
        ReminderTimerWorker.cancelReturnTimers(context)

        val exitDelaySeconds = if (simulated) 0L else config.exitDelayMinutes * 60L
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onGeofenceExit(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now,
                exitDelaySeconds = exitDelaySeconds,
                simulated = simulated,
                sourceLabel = sourceLabel
            )
            decision = result.decision
            summary = result.nextState.lastEventSummary
            result.nextState
        }

        val sourceTag = when {
            simulated -> "SIMULATOR"
            sourceLabel.equals("Wi-Fi", ignoreCase = true) -> "WIFI"
            else -> "GEOFENCE"
        }

        if (beforeSession.isAwayFromHome) {
            diagnosticLogger.log(
                source = sourceTag,
                eventType = "EXIT_DEDUPLICATED",
                summary = "Exit via $sourceLabel ignored (already away)",
                metadata = "pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
            )
            return "Already marked away from home ($sourceLabel logged)."
        }

        when (decision) {
            ReminderDecision.SCHEDULE_DELAYED_EXIT_REMINDER -> {
                ReminderTimerWorker.scheduleExitDelay(
                    context = context,
                    delaySeconds = exitDelaySeconds,
                    sourceLabel = sourceLabel,
                    simulated = simulated
                )
                diagnosticLogger.log(
                    source = "TIMER",
                    eventType = "EXIT_DELAY_SCHEDULED",
                    summary = "Queued silent reminder in ${config.exitDelayMinutes} min via $sourceLabel",
                    metadata = "delaySec=$exitDelaySeconds, pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
                )
            }

            ReminderDecision.POST_SILENT_REMINDER -> {
                val posted = postAwaySilentNotification(unchecked, sourceLabel, detail)
                if (!posted) return "Notification permission needed to post silent reminder."
            }

            else -> {
                diagnosticLogger.log(
                    source = sourceTag,
                    eventType = "EXIT_NO_NOTIF",
                    summary = summary,
                    metadata = "pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
                )
            }
        }

        return summary
    }

    suspend fun onExitDelayTimerFired(sourceLabel: String) {
        val unchecked = groceryRepository.getUncheckedItems()
        val now = System.currentTimeMillis()
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onExitDelayElapsed(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now,
                sourceLabel = sourceLabel
            )
            decision = result.decision
            summary = result.nextState.lastEventSummary
            result.nextState
        }

        if (decision == ReminderDecision.POST_SILENT_REMINDER) {
            postAwaySilentNotification(unchecked, sourceLabel, "after exit delay")
        } else {
            diagnosticLogger.log(
                source = "TIMER",
                eventType = "EXIT_DELAY_SKIPPED",
                summary = summary,
                metadata = "pending=${unchecked.size}"
            )
        }
    }

    private suspend fun postAwaySilentNotification(
        unchecked: List<com.kosha.grocery.data.local.GroceryItemEntity>,
        sourceLabel: String,
        detail: String
    ): Boolean {
        val posted = notificationManager.showSilentReminder(unchecked)
        if (!posted) {
            preferencesRepository.updateReminderSession { current ->
                current.copy(
                    isNotificationActive = false,
                    lastEventSummary = "Left home ($sourceLabel) — notification permission missing"
                )
            }
            diagnosticLogger.log(
                source = "NOTIF",
                eventType = "POST_FAILED_PERMISSION",
                summary = "Could not post silent reminder (permission missing)",
                metadata = "source=$sourceLabel, pending=${unchecked.size}"
            )
            return false
        }
        diagnosticLogger.log(
            source = "NOTIF",
            eventType = "SILENT_POSTED",
            summary = "Silent reminder posted via $sourceLabel (${unchecked.size} items)",
            metadata = "items=[${unchecked.take(5).joinToString { it.name }}]${if (detail.isNotBlank()) ", $detail" else ""}"
        )
        return true
    }

    suspend fun handleReturnHome(
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence",
        detail: String = ""
    ): String {
        val unchecked = groceryRepository.getUncheckedItems()
        val now = System.currentTimeMillis()
        val beforeSession = preferencesRepository.getReminderSession()
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onGeofenceEnter(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now,
                simulated = simulated,
                sourceLabel = sourceLabel
            )
            decision = result.decision
            summary = result.nextState.lastEventSummary
            result.nextState
        }

        val sourceTag = when {
            simulated -> "SIMULATOR"
            sourceLabel.equals("Wi-Fi", ignoreCase = true) -> "WIFI"
            else -> "GEOFENCE"
        }

        when (decision) {
            ReminderDecision.CANCEL_PENDING_EXIT_TIMER -> {
                ReminderTimerWorker.cancelExitDelay(context)
                diagnosticLogger.log(
                    source = "TIMER",
                    eventType = "EXIT_DELAY_CANCELLED",
                    summary = "Returned home ($sourceLabel) before delay elapsed — no reminder posted",
                    metadata = detail
                )
            }

            ReminderDecision.SCHEDULE_RETURN_WRAPUP -> {
                ReminderTimerWorker.cancelExitDelay(context)
                val settleSeconds = if (simulated) SIM_RETURN_SETTLE_SECONDS else REAL_RETURN_SETTLE_SECONDS
                ReminderTimerWorker.scheduleReturnWrapUp(
                    context = context,
                    delaySeconds = settleSeconds,
                    simulated = simulated
                )
                diagnosticLogger.log(
                    source = "TIMER",
                    eventType = "RETURN_WRAPUP_SCHEDULED",
                    summary = "Returned home ($sourceLabel) — will show 'Back home' note in ${settleSeconds}s",
                    metadata = "pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
                )
            }

            ReminderDecision.AUTO_DISMISS_LIST_CLEARED -> {
                ReminderTimerWorker.cancelAllTimers(context)
                notificationManager.cancelReminder()
                diagnosticLogger.log(
                    source = "NOTIF",
                    eventType = "CLEARED_ON_RETURN",
                    summary = "Returned home ($sourceLabel) with empty list — reminder cleared",
                    metadata = detail
                )
            }

            else -> {
                if (beforeSession.isAwayFromHome || simulated) {
                    diagnosticLogger.log(
                        source = sourceTag,
                        eventType = "ENTER_HOME",
                        summary = summary,
                        metadata = "wasNotifActive=${beforeSession.isNotificationActive}, wasInteracted=${beforeSession.userInteracted}${if (detail.isNotBlank()) ", $detail" else ""}"
                    )
                }
            }
        }
        return summary
    }

    suspend fun onReturnWrapUpTimerFired(simulated: Boolean) {
        val unchecked = groceryRepository.getUncheckedItems()
        val now = System.currentTimeMillis()
        val clearSeconds = if (simulated) SIM_WRAPUP_CLEAR_SECONDS else REAL_WRAPUP_CLEAR_SECONDS
        val clearLabel = if (simulated) "${clearSeconds}s" else "1 min"

        var decision = ReminderDecision.NONE
        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onReturnWrapUpElapsed(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now,
                clearDelayLabel = clearLabel
            )
            decision = result.decision
            result.nextState
        }

        when (decision) {
            ReminderDecision.SHOW_WELCOME_BACK_AND_SCHEDULE_CLEAR -> {
                notificationManager.showWelcomeBackWrapUp(unchecked, clearDelayLabel = clearLabel)
                ReminderTimerWorker.scheduleWrapUpClear(context, delaySeconds = clearSeconds)
                diagnosticLogger.log(
                    source = "NOTIF",
                    eventType = "WELCOME_BACK_UPDATED",
                    summary = "Updated reminder to 'Back home · ${unchecked.size} saved for next time' (clearing in $clearLabel)"
                )
            }

            ReminderDecision.AUTO_DISMISS_LIST_CLEARED -> {
                notificationManager.cancelReminder()
                diagnosticLogger.log(
                    source = "NOTIF",
                    eventType = "CLEARED_EMPTY_AT_HOME",
                    summary = "Items checked off during 90s settle — reminder cleared"
                )
            }

            else -> Unit
        }
    }

    suspend fun onWrapUpClearTimerFired() {
        val now = System.currentTimeMillis()
        var decision = ReminderDecision.NONE
        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onWrapUpClearElapsed(current, now)
            decision = result.decision
            result.nextState
        }

        if (decision == ReminderDecision.AUTO_DISMISS_WRAPUP_COMPLETE) {
            notificationManager.cancelReminder()
            diagnosticLogger.log(
                source = "NOTIF",
                eventType = "WRAPUP_AUTO_CLEARED",
                summary = "Auto-removed 'Back home' reminder after 1 minute"
            )
        }
    }

    suspend fun handleGeofenceExit(simulated: Boolean = false, detail: String = ""): String =
        handleLeaveHome(
            simulated = simulated,
            sourceLabel = if (simulated) "Simulator" else "Geofence",
            detail = detail
        )

    suspend fun handleGeofenceEnter(simulated: Boolean = false, detail: String = ""): String =
        handleReturnHome(
            simulated = simulated,
            sourceLabel = if (simulated) "Simulator" else "Geofence",
            detail = detail
        )

    suspend fun handleUserInteracted(
        reason: String,
        notificationStillVisible: Boolean = false
    ) {
        ReminderTimerWorker.cancelReturnTimers(context)
        val now = System.currentTimeMillis()
        preferencesRepository.updateReminderSession { current ->
            ReminderStateMachine.onUserInteracted(
                current = current,
                reason = reason,
                notificationStillVisible = notificationStillVisible,
                nowMs = now
            ).nextState
        }
        diagnosticLogger.log(
            source = "NOTIF",
            eventType = "USER_INTERACTED",
            summary = reason,
            metadata = "stillVisible=$notificationStillVisible"
        )
    }

    suspend fun handleSnooze() {
        ReminderTimerWorker.cancelAllTimers(context)
        val now = System.currentTimeMillis()
        preferencesRepository.updateReminderSession { current ->
            ReminderStateMachine.onSnooze(
                current = current,
                snoozeDurationMs = SNOOZE_FOUR_HOURS_MS,
                nowMs = now
            ).nextState
        }
        notificationManager.cancelReminder()
        diagnosticLogger.log(
            source = "NOTIF",
            eventType = "SNOOZED_4H",
            summary = "Silent reminder snoozed for 4 hours"
        )
    }

    suspend fun syncReminderWithCurrentList() {
        val unchecked = groceryRepository.getUncheckedItems()
        val now = System.currentTimeMillis()
        var decision = ReminderDecision.NONE

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onPendingItemsChanged(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now
            )
            decision = result.decision
            result.nextState
        }

        when (decision) {
            ReminderDecision.AUTO_DISMISS_LIST_CLEARED -> {
                ReminderTimerWorker.cancelReturnTimers(context)
                notificationManager.cancelReminder()
                diagnosticLogger.log(
                    source = "NOTIF",
                    eventType = "CLEARED_EMPTY_LIST",
                    summary = "All grocery items checked off — reminder dismissed"
                )
            }
            ReminderDecision.UPDATE_SILENT_REMINDER -> {
                notificationManager.showSilentReminder(unchecked)
            }
            else -> Unit
        }
    }

    suspend fun reconcileDetectionMonitors(config: HomeGeofenceConfig? = null): String {
        val active = config ?: preferencesRepository.getHomeConfig()
        val useGeofence = active.isEnabled &&
            active.hasLocation &&
            (active.detectionMode == DetectionMode.GEOFENCE || active.detectionMode == DetectionMode.BOTH)
        val useWifi = active.isEnabled &&
            active.hasWifi &&
            (active.detectionMode == DetectionMode.WIFI || active.detectionMode == DetectionMode.BOTH)

        val parts = mutableListOf<String>()

        if (useGeofence) {
            val res = geofenceManager.registerHomeGeofence(active)
            res.onSuccess {
                parts += "Geofence (${active.radiusMeters.toInt()}m)"
                diagnosticLogger.log(
                    source = "GEOFENCE",
                    eventType = "REGISTER_OK",
                    summary = "Home geofence armed (${active.radiusMeters.toInt()}m, delay=${active.exitDelayMinutes}m)",
                    metadata = "lat=${active.latitude}, lng=${active.longitude}, mode=${active.detectionMode.name}"
                )
            }.onFailure { err ->
                parts += "Geofence failed: ${err.message}"
                diagnosticLogger.log(
                    source = "GEOFENCE",
                    eventType = "REGISTER_FAIL",
                    summary = "Geofence failed: ${err.message}"
                )
            }
        } else {
            geofenceManager.removeHomeGeofence()
        }

        if (useWifi) {
            val res = WifiHomeHelper.startMonitor(context)
            res.onSuccess {
                parts += "Wi-Fi ('${active.homeWifiSsid}')"
            }.onFailure { err ->
                parts += "Wi-Fi monitor failed: ${err.message}"
                diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "START_SERVICE_FAIL",
                    summary = "Could not start Wi-Fi monitor: ${err.message}"
                )
            }
        } else {
            WifiHomeHelper.stopMonitor(context)
        }

        return if (parts.isEmpty()) {
            "Home Radar paused."
        } else {
            "Active: ${parts.joinToString(" + ")}"
        }
    }

    suspend fun logRawGeofenceEvent(
        transitionName: String,
        triggerLocation: Location?,
        errorCode: Int? = null
    ): String {
        val config = preferencesRepository.getHomeConfig()
        val detail = buildString {
            if (errorCode != null) {
                append("errorCode=$errorCode")
            }
            if (triggerLocation != null) {
                val distMeters = if (config.latitude != null && config.longitude != null) {
                    val results = FloatArray(1)
                    Location.distanceBetween(
                        config.latitude,
                        config.longitude,
                        triggerLocation.latitude,
                        triggerLocation.longitude,
                        results
                    )
                    results[0].toInt()
                } else {
                    -1
                }
                append(
                    String.format(
                        Locale.US,
                        "distFromHome=%dm, acc=%.0fm, provider=%s",
                        distMeters,
                        triggerLocation.accuracy,
                        triggerLocation.provider ?: "?"
                    )
                )
            } else if (errorCode == null) {
                append("triggerLocation=null")
            }
        }

        diagnosticLogger.log(
            source = "GEOFENCE",
            eventType = if (errorCode != null) "RAW_ERROR" else "RAW_$transitionName",
            summary = if (errorCode != null) {
                "Play Services geofence error ($errorCode)"
            } else {
                "Play Services reported $transitionName"
            },
            metadata = detail
        )
        return detail
    }

    suspend fun logManualMarker(label: String) {
        val config = preferencesRepository.getHomeConfig()
        val wifiNow = WifiHomeHelper.readCurrentWifiSsid(context).getOrNull() ?: "none"
        val gps = geofenceManager.captureCurrentLocation().getOrNull()
        val distText = if (gps != null && config.latitude != null && config.longitude != null) {
            val out = FloatArray(1)
            Location.distanceBetween(config.latitude, config.longitude, gps.latitude, gps.longitude, out)
            "${out[0].toInt()}m from Home"
        } else {
            "GPS n/a"
        }

        diagnosticLogger.log(
            source = "MARKER",
            eventType = "FIELD_TEST_MARK",
            summary = label,
            metadata = "wifi=$wifiNow, $distText, mode=${config.detectionMode.name}, exitDelay=${config.exitDelayMinutes}m"
        )
    }

    suspend fun resetForFreshFieldTest(): String {
        val now = System.currentTimeMillis()
        ReminderTimerWorker.cancelAllTimers(context)
        notificationManager.cancelReminder()
        preferencesRepository.updateReminderSession {
            com.kosha.grocery.data.preferences.ReminderSessionState(
                isAwayFromHome = false,
                isExitDelayPending = false,
                isNotificationActive = false,
                isReturnWrapUpPending = false,
                userInteracted = false,
                lastTransitionAtMs = now,
                lastEventSummary = "Reset to At Home — ready for field test",
                snoozedUntilMs = 0L
            )
        }
        diagnosticLogger.clearAll()
        val config = preferencesRepository.getHomeConfig()
        diagnosticLogger.log(
            source = "SYSTEM",
            eventType = "FIELD_TEST_RESET",
            summary = "Reset session to At Home, cleared timers/snooze/logs",
            metadata = "mode=${config.detectionMode.name}, exitDelay=${config.exitDelayMinutes}m, enabled=${config.isEnabled}"
        )
        val status = reconcileDetectionMonitors(config)
        return "Reset to At Home · $status"
    }

    suspend fun reregisterGeofenceIfEnabled() {
        diagnosticLogger.log(
            source = "SYSTEM",
            eventType = "BOOT_OR_UPDATE",
            summary = "Device rebooted or app updated — re-arming active radar"
        )
        reconcileDetectionMonitors()
    }
}
