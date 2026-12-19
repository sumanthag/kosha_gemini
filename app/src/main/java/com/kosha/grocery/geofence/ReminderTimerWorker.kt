package com.kosha.grocery.geofence

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kosha.grocery.KoshaApplication
import java.util.concurrent.TimeUnit

class ReminderTimerWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val WORK_EXIT_DELAY = "kosha_exit_delay_reminder"
        const val WORK_RETURN_WRAPUP = "kosha_return_wrapup_reminder"
        const val WORK_WRAPUP_CLEAR = "kosha_wrapup_clear_reminder"

        private const val KEY_ACTION = "timer_action"
        private const val KEY_SOURCE = "timer_source"
        private const val KEY_SIMULATED = "timer_simulated"

        private const val ACTION_EXIT_DELAY = "exit_delay"
        private const val ACTION_RETURN_WRAPUP = "return_wrapup"
        private const val ACTION_WRAPUP_CLEAR = "wrapup_clear"

        fun scheduleExitDelay(
            context: Context,
            delaySeconds: Long,
            sourceLabel: String,
            simulated: Boolean
        ) {
            val request = OneTimeWorkRequestBuilder<ReminderTimerWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_ACTION to ACTION_EXIT_DELAY,
                        KEY_SOURCE to sourceLabel,
                        KEY_SIMULATED to simulated
                    )
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_EXIT_DELAY,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun scheduleReturnWrapUp(
            context: Context,
            delaySeconds: Long,
            simulated: Boolean
        ) {
            val request = OneTimeWorkRequestBuilder<ReminderTimerWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_ACTION to ACTION_RETURN_WRAPUP,
                        KEY_SIMULATED to simulated
                    )
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_RETURN_WRAPUP,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun scheduleWrapUpClear(
            context: Context,
            delaySeconds: Long
        ) {
            val request = OneTimeWorkRequestBuilder<ReminderTimerWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_ACTION to ACTION_WRAPUP_CLEAR))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_WRAPUP_CLEAR,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelExitDelay(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_EXIT_DELAY)
        }

        fun cancelReturnTimers(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(WORK_RETURN_WRAPUP)
            wm.cancelUniqueWork(WORK_WRAPUP_CLEAR)
        }

        fun cancelAllTimers(context: Context) {
            cancelExitDelay(context)
            cancelReturnTimers(context)
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? KoshaApplication ?: return Result.success()
        val action = inputData.getString(KEY_ACTION) ?: return Result.success()
        val source = inputData.getString(KEY_SOURCE) ?: "Geofence"
        val simulated = inputData.getBoolean(KEY_SIMULATED, false)

        when (action) {
            ACTION_EXIT_DELAY -> app.container.geofenceCoordinator.onExitDelayTimerFired(source)
            ACTION_RETURN_WRAPUP -> app.container.geofenceCoordinator.onReturnWrapUpTimerFired(simulated)
            ACTION_WRAPUP_CLEAR -> app.container.geofenceCoordinator.onWrapUpClearTimerFired()
        }
        return Result.success()
    }
}
