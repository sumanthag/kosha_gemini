package com.kosha.grocery.geofence

import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.repository.GroceryRepository

class GeofenceEventCoordinator(
    private val groceryRepository: GroceryRepository,
    private val preferencesRepository: HomePreferencesRepository,
    private val notificationManager: ReminderNotificationManager,
    private val geofenceManager: HomeGeofenceManager
) {
    companion object {
        private const val SNOOZE_FOUR_HOURS_MS = 4 * 60 * 60 * 1000L
    }

    suspend fun handleGeofenceExit(simulated: Boolean = false): String {
        val unchecked = groceryRepository.getUncheckedItems()
        val now = System.currentTimeMillis()
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onGeofenceExit(
                current = current,
                pendingItemCount = unchecked.size,
                nowMs = now,
                simulated = simulated
            )
            decision = result.decision
            summary = result.nextState.lastEventSummary
            result.nextState
        }

        if (decision == ReminderDecision.POST_SILENT_REMINDER) {
            val posted = notificationManager.showSilentReminder(unchecked)
            if (!posted) {
                preferencesRepository.updateReminderSession { current ->
                    current.copy(
                        isNotificationActive = false,
                        lastEventSummary = "Left home — grant notification permission to show silent reminders"
                    )
                }
                return "Notification permission needed to post silent reminder."
            }
        }
        return summary
    }

    suspend fun handleGeofenceEnter(simulated: Boolean = false): String {
        val now = System.currentTimeMillis()
        var decision = ReminderDecision.NONE
        var summary = ""

        preferencesRepository.updateReminderSession { current ->
            val result = ReminderStateMachine.onGeofenceEnter(
                current = current,
                nowMs = now,
                simulated = simulated
            )
            decision = result.decision
            summary = result.nextState.lastEventSummary
            result.nextState
        }

        if (decision == ReminderDecision.AUTO_DISMISS_UNTOUCHED_ON_RETURN) {
            notificationManager.cancelReminder()
        }
        return summary
    }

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
            ReminderDecision.AUTO_DISMISS_LIST_CLEARED -> notificationManager.cancelReminder()
            ReminderDecision.UPDATE_SILENT_REMINDER -> notificationManager.showSilentReminder(unchecked)
            else -> Unit
        }
    }

    suspend fun reregisterGeofenceIfEnabled() {
        val config = preferencesRepository.getHomeConfig()
        if (config.isEnabled && config.hasLocation) {
            geofenceManager.registerHomeGeofence(config)
        }
    }
}
