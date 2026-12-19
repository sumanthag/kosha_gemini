package com.kosha.grocery.geofence

import com.kosha.grocery.data.preferences.ReminderSessionState

enum class ReminderDecision {
    NONE,
    SCHEDULE_DELAYED_EXIT_REMINDER,
    POST_SILENT_REMINDER,
    UPDATE_SILENT_REMINDER,
    CANCEL_PENDING_EXIT_TIMER,
    SCHEDULE_RETURN_WRAPUP,
    SHOW_WELCOME_BACK_AND_SCHEDULE_CLEAR,
    AUTO_DISMISS_WRAPUP_COMPLETE,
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
        exitDelaySeconds: Long = 0L,
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence"
    ): ReminderTransitionResult {
        val tag = if (simulated) " (simulated)" else " via $sourceLabel"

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
                    isExitDelayPending = false,
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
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
                    isExitDelayPending = false,
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Left home$tag — reminder snoozed"
                ),
                decision = ReminderDecision.NONE
            )
        }

        if (exitDelaySeconds > 0L) {
            val delayLabel = if (exitDelaySeconds >= 60L && exitDelaySeconds % 60L == 0L) {
                "${exitDelaySeconds / 60L} min"
            } else {
                "${exitDelaySeconds}s"
            }
            return ReminderTransitionResult(
                nextState = current.copy(
                    isAwayFromHome = true,
                    isExitDelayPending = true,
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
                    userInteracted = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Left home$tag — silent reminder queued in $delayLabel"
                ),
                decision = ReminderDecision.SCHEDULE_DELAYED_EXIT_REMINDER
            )
        }

        val itemWord = if (pendingItemCount == 1) "item" else "items"
        return ReminderTransitionResult(
            nextState = current.copy(
                isAwayFromHome = true,
                isExitDelayPending = false,
                isNotificationActive = true,
                isReturnWrapUpPending = false,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Left home$tag — silent reminder posted ($pendingItemCount $itemWord)"
            ),
            decision = ReminderDecision.POST_SILENT_REMINDER
        )
    }

    fun onExitDelayElapsed(
        current: ReminderSessionState,
        pendingItemCount: Int,
        nowMs: Long,
        sourceLabel: String
    ): ReminderTransitionResult {
        if (!current.isAwayFromHome || !current.isExitDelayPending) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        if (pendingItemCount <= 0) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isExitDelayPending = false,
                    isNotificationActive = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Exit delay finished — list is now empty, stayed silent"
                ),
                decision = ReminderDecision.NONE
            )
        }
        if (nowMs < current.snoozedUntilMs) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isExitDelayPending = false,
                    isNotificationActive = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Exit delay finished — reminder snoozed"
                ),
                decision = ReminderDecision.NONE
            )
        }
        val itemWord = if (pendingItemCount == 1) "item" else "items"
        return ReminderTransitionResult(
            nextState = current.copy(
                isExitDelayPending = false,
                isNotificationActive = true,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Away from home ($sourceLabel) — silent reminder posted ($pendingItemCount $itemWord)"
            ),
            decision = ReminderDecision.POST_SILENT_REMINDER
        )
    }

    fun onGeofenceEnter(
        current: ReminderSessionState,
        pendingItemCount: Int,
        nowMs: Long,
        simulated: Boolean = false,
        sourceLabel: String = if (simulated) "Simulator" else "Geofence"
    ): ReminderTransitionResult {
        val tag = if (simulated) " (simulated)" else " via $sourceLabel"

        // Returned before the 5-minute exit delay ever posted a notification
        if (current.isExitDelayPending && !current.isNotificationActive) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isAwayFromHome = false,
                    isExitDelayPending = false,
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
                    userInteracted = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "Returned home$tag before delay — queued reminder cancelled"
                ),
                decision = ReminderDecision.CANCEL_PENDING_EXIT_TIMER
            )
        }

        // Returned home while silent reminder is still active
        if (current.isNotificationActive) {
            return if (pendingItemCount > 0) {
                val settleLabel = if (simulated) "3s" else "90s"
                ReminderTransitionResult(
                    nextState = current.copy(
                        isAwayFromHome = false,
                        isExitDelayPending = false,
                        isNotificationActive = true,
                        isReturnWrapUpPending = true,
                        lastTransitionAtMs = nowMs,
                        lastEventSummary = "Returned home$tag — updating reminder in $settleLabel ($pendingItemCount left)"
                    ),
                    decision = ReminderDecision.SCHEDULE_RETURN_WRAPUP
                )
            } else {
                ReminderTransitionResult(
                    nextState = current.copy(
                        isAwayFromHome = false,
                        isExitDelayPending = false,
                        isNotificationActive = false,
                        isReturnWrapUpPending = false,
                        userInteracted = false,
                        lastTransitionAtMs = nowMs,
                        lastEventSummary = "Returned home$tag — all items checked, reminder cleared"
                    ),
                    decision = ReminderDecision.AUTO_DISMISS_LIST_CLEARED
                )
            }
        }

        return ReminderTransitionResult(
            nextState = current.copy(
                isAwayFromHome = false,
                isExitDelayPending = false,
                isNotificationActive = false,
                isReturnWrapUpPending = false,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = if (current.userInteracted) {
                    "Returned home$tag — session reset after interaction"
                } else {
                    "Returned home$tag"
                }
            ),
            decision = ReminderDecision.NONE
        )
    }

    fun onReturnWrapUpElapsed(
        current: ReminderSessionState,
        pendingItemCount: Int,
        nowMs: Long,
        clearDelayLabel: String = "1 min"
    ): ReminderTransitionResult {
        if (current.isAwayFromHome || !current.isReturnWrapUpPending) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        if (pendingItemCount <= 0) {
            return ReminderTransitionResult(
                nextState = current.copy(
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
                    userInteracted = false,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "All items checked off at home — reminder cleared"
                ),
                decision = ReminderDecision.AUTO_DISMISS_LIST_CLEARED
            )
        }
        val itemWord = if (pendingItemCount == 1) "item" else "items"
        return ReminderTransitionResult(
            nextState = current.copy(
                isReturnWrapUpPending = false,
                isNotificationActive = true,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Back home note shown ($pendingItemCount $itemWord for next time) — clearing in $clearDelayLabel"
            ),
            decision = ReminderDecision.SHOW_WELCOME_BACK_AND_SCHEDULE_CLEAR
        )
    }

    fun onWrapUpClearElapsed(
        current: ReminderSessionState,
        nowMs: Long
    ): ReminderTransitionResult {
        if (current.isAwayFromHome) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        return ReminderTransitionResult(
            nextState = current.copy(
                isNotificationActive = false,
                isReturnWrapUpPending = false,
                userInteracted = false,
                lastTransitionAtMs = nowMs,
                lastEventSummary = "Back home reminder auto-cleared"
            ),
            decision = ReminderDecision.AUTO_DISMISS_WRAPUP_COMPLETE
        )
    }

    fun onUserInteracted(
        current: ReminderSessionState,
        reason: String,
        notificationStillVisible: Boolean,
        nowMs: Long
    ): ReminderTransitionResult {
        if (!current.isNotificationActive && !current.isAwayFromHome && !current.isReturnWrapUpPending) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        return ReminderTransitionResult(
            nextState = current.copy(
                isNotificationActive = notificationStillVisible,
                isReturnWrapUpPending = false,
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
                isExitDelayPending = false,
                isNotificationActive = false,
                isReturnWrapUpPending = false,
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
        if (!current.isNotificationActive && !current.isReturnWrapUpPending) {
            return ReminderTransitionResult(current, ReminderDecision.NONE)
        }
        return if (pendingItemCount <= 0) {
            ReminderTransitionResult(
                nextState = current.copy(
                    isNotificationActive = false,
                    isReturnWrapUpPending = false,
                    userInteracted = true,
                    lastTransitionAtMs = nowMs,
                    lastEventSummary = "All groceries checked off — reminder cleared"
                ),
                decision = ReminderDecision.AUTO_DISMISS_LIST_CLEARED
            )
        } else if (current.isNotificationActive && current.isAwayFromHome) {
            ReminderTransitionResult(
                nextState = current,
                decision = ReminderDecision.UPDATE_SILENT_REMINDER
            )
        } else {
            ReminderTransitionResult(current, ReminderDecision.NONE)
        }
    }
}
