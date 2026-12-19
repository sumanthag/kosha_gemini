package com.kosha.grocery.geofence

import com.kosha.grocery.data.preferences.ReminderSessionState

enum class ReminderDecision {
    NONE,
    POST_SILENT_REMINDER,
    UPDATE_SILENT_REMINDER,
    AUTO_DISMISS_UNTOUCHED_ON_RETURN,
    AUTO_DISMISS_LIST_CLEARED,
    DISMISS_SNOOZED
}

data class ReminderTransitionResult(
    val nextState: ReminderSessionState,
    val decision: ReminderDecision
)

object ReminderStateMachine {

    fun onGeofenceExit(
        current: ReminderSessionState,
        pendingItemCount: Int,
        nowMs: Long,
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence"
    ): ReminderTransitionResult {
        val tag = if (simulated) " (simulated)" else " via $sourceLabel"

        // Deduplicate multi-source exit triggers (e.g., Wi-Fi already marked away before GPS geofence fired)
        if (current.isAwayFromHome) {
            return ReminderTransitionResult(
                nextState = current,
                decision = ReminderDecision.NONE
            )
        }

        if (pendingItemCount <= 0) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isAwayFromHome = true,
                    isNotificationActive = false,
                    userInteracted = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Left home$tag — pantry list is empty, stayed silent"
                ),
                decision = ReminderDecision.NONE
            )
        }

        if (nowMs < current.snoozedUntilMs) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isAwayFromHome = true,
                    isNotificationActive = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Left home$tag — reminder snoozed"
                ),
                decision = ReminderDecision.NONE
            )
        }

        val itemWord = if (pendingItemCount == 1) "item" else "items"
        return ReminderTransitionResult(
            nextState = current.copy(
                isAwayFromHome = true,
                isNotificationActive = true,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Left home$tag — silent reminder posted ($pendingItemCount $itemWord)"
            ),
            decision = ReminderDecision.POST_SILENT_REMINDER
        )
    }

    fun onGeofenceEnter(
        current: ReminderSessionState,
        nowMs: Long,
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence"
    ): ReminderTransitionResult {
        val tag = if (simulated) " (simulated)" else " via $sourceLabel"
        val shouldAutoDismiss = current.isNotificationActive && !current.userInteracted
        val summary = when {
            shouldAutoDismiss -> "Returned home$tag — untouched silent reminder auto-dismissed"
            current.userInteracted -> "Returned home$tag — session reset after interaction"
            else -> "Returned home$tag"
        }

        return ReminderTransitionResult(
            nextState = current.copy(
                isAwayFromHome = false,
                isNotificationActive = false,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = summary
            ),
            decision = if (shouldAutoDismiss) {
                ReminderDecision.AUTO_DISMISS_UNTOUCHED_ON_RETURN
            } else {
                ReminderDecision.NONE
            }
        )
    }

    fun onUserInteracted(
        current: ReminderSessionState,
        reason: String,
        notificationStillVisible: Boolean,
        nowMs: Long
    ): ReminderTransitionResult {
        if (!current.isNotificationActive && !current.isAwayFromHome) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        return ReminderTransitionResult(
            nextState = current.copy(
                isNotificationActive = notificationStillVisible,
                userInteracted = true,
                lastTransitionAtMs = nowMs,
                lastEventSummary = reason
            ),
            decision = ReminderDecision.NONE
        )
    }

    fun onSnooze(
        current: ReminderSessionState,
        snoozeDurationMs: Long,
        nowMs: Long
    ): ReminderTransitionResult {
        return ReminderTransitionResult(
            nextState = current.copy(
                isNotificationActive = false,
                userInteracted = true,
                snoozedUntilMs = nowMs + snoozeDurationMs,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Reminder snoozed"
            ),
            decision = ReminderDecision.DISMISS_SNOOZED
        )
    }

    fun onPendingItemsChanged(
        current: ReminderSessionState,
        pendingItemCount: Int,
        nowMs: Long
    ): ReminderTransitionResult {
        if (!current.isNotificationActive) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        return if (pendingItemCount <= 0) {
            ReminderTransitionResult(
                nextState = current.copy(
                    isNotificationActive = false,
                    userInteracted = true,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "All groceries checked off — reminder cleared"
                ),
                decision = ReminderDecision.AUTO_DISMISS_LIST_CLEARED
            )
        } else {
            ReminderTransitionResult(
                nextState = current,
                decision = ReminderDecision.UPDATE_SILENT_REMINDER
            )
        }
    }
}
