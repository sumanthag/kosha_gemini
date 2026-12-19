package com.kosha.grocery

import android.app.Application
import com.kosha.grocery.data.local.KoshaDatabase
import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.repository.GroceryRepository
import com.kosha.grocery.data.repository.LocalGroceryRepository
import com.kosha.grocery.diagnostics.DiagnosticLogger
import com.kosha.grocery.geofence.GeofenceEventCoordinator
import com.kosha.grocery.geofence.HomeGeofenceManager
import com.kosha.grocery.geofence.ReminderNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KoshaContainer(application: Application) {
    private val database: KoshaDatabase = KoshaDatabase.build(application)

    val groceryRepository: GroceryRepository = LocalGroceryRepository(database.groceryDao())
    val diagnosticLogger = DiagnosticLogger(application, database.diagnosticDao())
    val homePreferencesRepository = HomePreferencesRepository(application)
    val notificationManager = ReminderNotificationManager(application)
    val geofenceManager = HomeGeofenceManager(application)
    val geofenceCoordinator = GeofenceEventCoordinator(
        context = application,
        groceryRepository = groceryRepository,
        preferencesRepository = homePreferencesRepository,
        notificationManager = notificationManager,
        geofenceManager = geofenceManager,
        diagnosticLogger = diagnosticLogger
    )
}

class KoshaApplication : Application() {
    lateinit var container: KoshaContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = KoshaContainer(this)
        container.notificationManager.ensureChannel()
        appScope.launch {
            container.groceryRepository.ensureSeeded()
        }
    }
}
