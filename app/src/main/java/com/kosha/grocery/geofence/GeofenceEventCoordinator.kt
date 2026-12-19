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
    }

    suspend fun handleLeaveHome(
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
            val result = ReminderStateMachine.onGeofenceExit(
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

        if (beforeSession.isAwayFromHome) {
            diagnosticLogger.log(
                source = sourceTag,
                eventType = "EXIT_DEDUPLICATED",
                summary = "Exit via $sourceLabel ignored (already away)",
                metadata = "pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
            )
            return "Already marked away from home ($sourceLabel logged)."
        }

        if (decision == ReminderDecision.POST_SILENT_REMINDER) {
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
                return "Notification permission needed to post silent reminder."
            }
            diagnosticLogger.log(
                source = "NOTIF",
                eventType = "SILENT_POSTED",
                summary = "Silent reminder posted via $sourceLabel (${unchecked.size} items)",
                metadata = "items=[${unchecked.take(5).joinToString { it.name }}]${if (detail.isNotBlank()) ", $detail" else ""}"
            )
        } else {
            diagnosticLogger.log(
                source = sourceTag,
                eventType = "EXIT_NO_NOTIF",
                summary = summary,
                metadata = "pending=${unchecked.size}${if (detail.isNotBlank()) ", $detail" else ""}"
            )
        }

        return summary
    }

    suspend fun handleReturnHome(
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence",
        detail: String = ""
    ): String {
        val now = System.currentTimeMillis()
        val beforeSession = preferencesRepository.getReminderSession()
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onGeofenceEnter(
                current = current,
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

        if (decision == ReminderDecision.AUTO_DISMISS_UNTOUCHED_ON_RETURN) {
            notificationManager.cancelReminder()
            diagnosticLogger.log(
                source = "NOTIF",
                eventType = "AUTO_DISMISSED_HOME",
                summary = "Untouched silent reminder auto-dismissed on return ($sourceLabel)",
                metadata = detail
            )
        } else if (beforeSession.isAwayFromHome || simulated) {
            diagnosticLogger.log(
                source = sourceTag,
                eventType = "ENTER_HOME",
                summary = summary,
                metadata = "wasNotifActive=${beforeSession.isNotificationActive}, wasInteracted=${beforeSession.userInteracted}${if (detail.isNotBlank()) ", $detail" else ""}"
            )
        }
        return summary
    }

    // Legacy aliases preserved for cleanliness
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
                    summary = "Home geofence armed (${active.radiusMeters.toInt()}m)",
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
            metadata = "wifi=$wifiNow, $distText, mode=${config.detectionMode.name}"
        )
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
