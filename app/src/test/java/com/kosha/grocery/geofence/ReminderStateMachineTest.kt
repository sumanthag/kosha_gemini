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
    fun exitHomeWithPendingItems_postsSilentReminder() {
        val initial = ReminderSessionState()
        val result = ReminderStateMachine.onGeofenceExit(
            current = initial,
            pendingItemCount = 3,
            nowMs = 1_000L
        )

        assertEquals(ReminderDecision.POST_SILENT_REMINDER, result.decision)
        assertTrue(result.nextState.isAwayFromHome)
        assertTrue(result.nextState.isNotificationActive)
        assertFalse(result.nextState.userInteracted)
    }

    @Test
    fun exitHomeWithEmptyList_doesNotPostNotification() {
        val initial = ReminderSessionState()
        val result = ReminderStateMachine.onGeofenceExit(
            current = initial,
            pendingItemCount = 0,
            nowMs = 1_000L
        )

        assertEquals(ReminderDecision.NONE, result.decision)
        assertTrue(result.nextState.isAwayFromHome)
        assertFalse(result.nextState.isNotificationActive)
    }

    @Test
    fun returnHomeWithoutInteraction_autoDismissesSilentReminder() {
        val afterExit = ReminderStateMachine.onGeofenceExit(
            current = ReminderSessionState(),
            pendingItemCount = 2,
            nowMs = 1_000L
        ).nextState

        val afterEnter = ReminderStateMachine.onGeofenceEnter(
            current = afterExit,
            nowMs = 5_000L
        )

        assertEquals(ReminderDecision.AUTO_DISMISS_UNTOUCHED_ON_RETURN, afterEnter.decision)
        assertFalse(afterEnter.nextState.isAwayFromHome)
        assertFalse(afterEnter.nextState.isNotificationActive)
        assertFalse(afterEnter.nextState.userInteracted)
    }

    @Test
    fun returnHomeAfterUserInteracted_resetsWithoutRedundantDismiss() {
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
            nowMs = 5_000L
        )

        assertEquals(ReminderDecision.NONE, afterEnter.decision)
        assertFalse(afterEnter.nextState.isAwayFromHome)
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

        // Return home while snooze is still active
        val backHomeDuringSnooze = ReminderStateMachine.onGeofenceEnter(
            current = snoozed.nextState,
            nowMs = 3_000L
        ).nextState

        // Leave home again before snooze expires -> suppressed
        val duringSnooze = ReminderStateMachine.onGeofenceExit(
            current = backHomeDuringSnooze,
            pendingItemCount = 4,
            nowMs = 5_000L
        )
        assertEquals(ReminderDecision.NONE, duringSnooze.decision)

        // Return home, then leave after snooze expires -> posts reminder
        val backHomeAfterSnooze = ReminderStateMachine.onGeofenceEnter(
            current = duringSnooze.nextState,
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
