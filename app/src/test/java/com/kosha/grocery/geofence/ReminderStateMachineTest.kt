package com.kosha.grocery.geofence

import com.kosha.grocery.data.model.GroceryCategory
import com.kosha.grocery.data.preferences.ReminderSessionState
import com.kosha.grocery.ui.list.inferGroceryCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderStateMachineTest {

    @Test
    fun exitHomeWith5MinDelay_queuesDelayedReminderThenPostsWhenElapsed() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 3,
            nowMs = 1_000L,
            exitDelaySeconds = 300L
        )
        assertEquals(ReminderDecision.SCHEDULE_DELAYED_EXIT_REMINDER, afterExit.decision)
        assertTrue(afterExit.nextState.isAwayFromHome)
        assertTrue(afterExit.nextState.isExitDelayPending)
        assertFalse(afterExit.nextState.isNotificationActive)

        val after5Min = ReminderStateMachine.onExitDelayElapsed(
            current = afterExit.nextState,
            pendingItemCount = 3,
            nowMs = 301_000L,
            sourceLabel = "Geofence"
        )
        assertEquals(ReminderDecision.POST_SILENT_REMINDER, after5Min.decision)
        assertFalse(after5Min.nextState.isExitDelayPending)
        assertTrue(after5Min.nextState.isNotificationActive)
    }

    @Test
    fun returnHomeBefore5MinDelay_cancelsSilentlyWithNoNotification() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 2,
            nowMs = 1_000L,
            exitDelaySeconds = 300L
        ).nextState

        val earlyReturn = ReminderStateMachine.onGeofenceEnter(
            current = afterExit,
            pendingItemCount = 2,
            nowMs = 90_000L
        )
        assertEquals(ReminderDecision.CANCEL_PENDING_EXIT_TIMER, earlyReturn.decision)
        assertFalse(earlyReturn.nextState.isAwayFromHome)
        assertFalse(earlyReturn.nextState.isExitDelayPending)
        assertFalse(earlyReturn.nextState.isNotificationActive)
    }

    @Test
    fun exitHomeWithEmptyList_doesNotPostOrSchedule() {
        val result = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 0,
            nowMs = 1_000L,
            exitDelaySeconds = 300L
        )
        assertEquals(ReminderDecision.NONE, result.decision)
        assertTrue(result.nextState.isAwayFromHome)
        assertFalse(result.nextState.isExitDelayPending)
        assertFalse(result.nextState.isNotificationActive)
    }

    @Test
    fun returnHomeWithUncheckedItems_waits90sUpdatesWelcomeBackThenClearsAfter60s() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 4,
            nowMs = 1_000L,
            exitDelaySeconds = 0L
        ).nextState

        val onReturn = ReminderStateMachine.onGeofenceEnter(
            current = afterExit,
            pendingItemCount = 4,
            nowMs = 600_000L
        )
        assertEquals(ReminderDecision.SCHEDULE_RETURN_WRAPUP, onReturn.decision)
        assertFalse(onReturn.nextState.isAwayFromHome)
        assertTrue(onReturn.nextState.isReturnWrapUpPending)
        assertTrue(onReturn.nextState.isNotificationActive)

        val after90s = ReminderStateMachine.onReturnWrapUpElapsed(
            current = onReturn.nextState,
            pendingItemCount = 4,
            nowMs = 690_000L
        )
        assertEquals(ReminderDecision.SHOW_WELCOME_BACK_AND_SCHEDULE_CLEAR, after90s.decision)
        assertFalse(after90s.nextState.isReturnWrapUpPending)
        assertTrue(after90s.nextState.isNotificationActive)

        val afterAnother60s = ReminderStateMachine.onWrapUpClearElapsed(
            current = after90s.nextState,
            nowMs = 750_000L
        )
        assertEquals(ReminderDecision.AUTO_DISMISS_WRAPUP_COMPLETE, afterAnother60s.decision)
        assertFalse(afterAnother60s.nextState.isNotificationActive)
    }

    @Test
    fun returnHomeAfterUserDismissedNotification_resetsCleanlyWithoutRepopping() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 2,
            nowMs = 1_000L
        ).nextState

        val afterTap = ReminderStateMachine.onUserInteracted(
            current = afterExit,
            reason = "Opened list",
            notificationStillVisible = false,
            nowMs = 2_000L
        ).nextState

        val afterEnter = ReminderStateMachine.onGeofenceEnter(
            current = afterTap,
            pendingItemCount = 2,
            nowMs = 5_000L
        )
        assertEquals(ReminderDecision.NONE, afterEnter.decision)
        assertFalse(afterEnter.nextState.isReturnWrapUpPending)
        assertFalse(afterEnter.nextState.isNotificationActive)
    }

    @Test
    fun allItemsCheckedWhileOut_autoDismissesReminder() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 1,
            nowMs = 1_000L
        ).nextState

        val afterClear = ReminderStateMachine.onPendingItemsChanged(
            current = afterExit,
            pendingItemCount = 0,
            nowMs = 3_000L
        )
        assertEquals(ReminderDecision.AUTO_DISMISS_LIST_CLEARED, afterClear.decision)
        assertFalse(afterClear.nextState.isNotificationActive)
    }

    @Test
    fun snoozeSuppressesExitUntilWindowExpires() {
        val snoozed = ReminderStateMachine.onSnooze(
            current = ReminderSessionState(isAwayFromHome = true, isNotificationActive = true),
            snoozeDurationMs = 10_000L,
            nowMs = 1_000L
        )
        assertEquals(ReminderDecision.DISMISS_SNOOZED, snoozed.decision)

        val backHomeDuringSnooze = ReminderStateMachine.onGeofenceEnter(
            current = snoozed.nextState,
            pendingItemCount = 4,
            nowMs = 3_000L
        ).nextState

        val duringSnooze = ReminderStateMachine.onGeofenceExit(
            current = backHomeDuringSnooze,
            pendingItemCount = 4,
            nowMs = 5_000L
        )
        assertEquals(ReminderDecision.NONE, duringSnooze.decision)

        val backHomeAfterSnooze = ReminderStateMachine.onGeofenceEnter(
            current = duringSnooze.nextState,
            pendingItemCount = 4,
            nowMs = 11_500L
        ).nextState

        val afterSnooze = ReminderStateMachine.onGeofenceExit(
            current = backHomeAfterSnooze,
            pendingItemCount = 4,
            nowMs = 12_000L
        )
        assertEquals(ReminderDecision.POST_SILENT_REMINDER, afterSnooze.decision)
    }

    @Test
    fun hybridMode_secondExitSignalDoesNotDuplicateOrResetInteraction() {
        val afterWifiExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 3,
            nowMs = 1_000L,
            sourceLabel = "Wi-Fi"
        )
        assertEquals(ReminderDecision.POST_SILENT_REMINDER, afterWifiExit.decision)

        val afterUserTap = ReminderStateMachine.onUserInteracted(
            current = afterWifiExit.nextState,
            reason = "Tapped notification",
            notificationStillVisible = false,
            nowMs = 2_000L
        ).nextState

        val laterGpsExit = ReminderStateMachine.onGeofenceExit(
            current = afterUserTap,
            pendingItemCount = 3,
            nowMs = 4_000L,
            sourceLabel = "Geofence"
        )
        assertEquals(ReminderDecision.NONE, laterGpsExit.decision)
        assertTrue(laterGpsExit.nextState.userInteracted)
        assertFalse(laterGpsExit.nextState.isNotificationActive)
    }

    @Test
    fun categoryInferenceMatchesCommonHouseholdGroceries() {
        assertEquals(GroceryCategory.DAIRY, inferGroceryCategory("Amul Milk"))
        assertEquals(GroceryCategory.PRODUCE, inferGroceryCategory("Fresh Coriander"))
        assertEquals(GroceryCategory.HOUSEHOLD, inferGroceryCategory("Vim Dish Soap"))
        assertEquals(GroceryCategory.PANTRY, inferGroceryCategory("Whole wheat atta"))
        assertEquals(GroceryCategory.SNACKS, inferGroceryCategory("Sourdough Bread"))
    }
}
