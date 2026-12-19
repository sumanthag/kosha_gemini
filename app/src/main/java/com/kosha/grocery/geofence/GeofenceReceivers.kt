package com.kosha.grocery.geofence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.kosha.grocery.KoshaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeofenceBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? KoshaApplication ?: return
        val event = GeofencingEvent.fromIntent(intent) ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (event.hasError()) {
                    app.container.geofenceCoordinator.logRawGeofenceEvent(
                        transitionName = "ERROR",
                        triggerLocation = null,
                        errorCode = event.errorCode
                    )
                    return@launch
                }

                when (event.geofenceTransition) {
                    Geofence.GEOFENCE_TRANSITION_EXIT -> {
                        val detail = app.container.geofenceCoordinator.logRawGeofenceEvent(
                            transitionName = "EXIT",
                            triggerLocation = event.triggeringLocation
                        )
                        app.container.geofenceCoordinator.handleGeofenceExit(
                            simulated = false,
                            detail = detail
                        )
                    }
                    Geofence.GEOFENCE_TRANSITION_ENTER -> {
                        val detail = app.container.geofenceCoordinator.logRawGeofenceEvent(
                            transitionName = "ENTER",
                            triggerLocation = event.triggeringLocation
                        )
                        app.container.geofenceCoordinator.handleGeofenceEnter(
                            simulated = false,
                            detail = detail
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? KoshaApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ReminderNotificationManager.ACTION_DISMISSED -> {
                        app.container.geofenceCoordinator.handleUserInteracted(
                            reason = "Dismissed silent reminder manually",
                            notificationStillVisible = false
                        )
                    }
                    ReminderNotificationManager.ACTION_SNOOZE -> {
                        app.container.geofenceCoordinator.handleSnooze()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = context.applicationContext as? KoshaApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.geofenceCoordinator.reregisterGeofenceIfEnabled()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
