package com.kosha.grocery.ui.geofence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.preferences.ReminderSessionState
import com.kosha.grocery.data.repository.GroceryRepository
import com.kosha.grocery.geofence.GeofenceEventCoordinator
import com.kosha.grocery.geofence.HomeGeofenceManager
import com.kosha.grocery.geofence.ReminderNotificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionStatus(
    val notificationsGranted: Boolean = false,
    val fineLocationGranted: Boolean = false,
    val backgroundLocationGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
) {
    val allReady: Boolean
        get() = notificationsGranted &&
            fineLocationGranted &&
            backgroundLocationGranted &&
            batteryUnrestricted

    val readyCount: Int
        get() = listOf(
            notificationsGranted,
            fineLocationGranted,
            backgroundLocationGranted,
            batteryUnrestricted
        ).count { it }
}

data class GeofenceUiState(
    val homeConfig: HomeGeofenceConfig = HomeGeofenceConfig(),
    val session: ReminderSessionState = ReminderSessionState(),
    val pendingItemCount: Int = 0,
    val permissions: PermissionStatus = PermissionStatus(),
    val isOnePlusDevice: Boolean = false,
    val permissionGuideSeen: Boolean = true,
    val isCapturingLocation: Boolean = false,
    val statusBanner: String? = null
)

class GeofenceViewModel(
    private val groceryRepository: GroceryRepository,
    private val preferencesRepository: HomePreferencesRepository,
    private val geofenceManager: HomeGeofenceManager,
    private val notificationManager: ReminderNotificationManager,
    private val geofenceCoordinator: GeofenceEventCoordinator
) : ViewModel() {

    private val permissionsFlow = MutableStateFlow(readPermissions())
    private val capturingFlow = MutableStateFlow(false)
    private val bannerFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<GeofenceUiState> = combine(
        preferencesRepository.homeConfigFlow,
        preferencesRepository.reminderSessionFlow,
        groceryRepository.uncheckedCount,
        permissionsFlow,
        preferencesRepository.permissionGuideSeenFlow,
        capturingFlow,
        bannerFlow
    ) { values ->
        GeofenceUiState(
            homeConfig = values[0] as HomeGeofenceConfig,
            session = values[1] as ReminderSessionState,
            pendingItemCount = values[2] as Int,
            permissions = values[3] as PermissionStatus,
            isOnePlusDevice = geofenceManager.isOnePlusDevice(),
            permissionGuideSeen = values[4] as Boolean,
            isCapturingLocation = values[5] as Boolean,
            statusBanner = values[6] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GeofenceUiState(
            permissions = readPermissions(),
            isOnePlusDevice = geofenceManager.isOnePlusDevice()
        )
    )

    private fun readPermissions(): PermissionStatus = PermissionStatus(
        notificationsGranted = notificationManager.canPostNotifications(),
        fineLocationGranted = geofenceManager.hasFineLocationPermission(),
        backgroundLocationGranted = geofenceManager.hasBackgroundLocationPermission(),
        batteryUnrestricted = geofenceManager.isIgnoringBatteryOptimizations()
    )

    fun markPermissionGuideSeen() {
        viewModelScope.launch {
            preferencesRepository.setPermissionGuideSeen(true)
        }
    }

    fun refreshPermissions() {
        val updated = readPermissions()
        permissionsFlow.value = updated
        if (updated.allReady) {
            viewModelScope.launch {
                val config = preferencesRepository.getHomeConfig()
                if (config.hasLocation && config.isEnabled) {
                    geofenceManager.registerHomeGeofence(config)
                }
            }
        }
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun captureCurrentLocationAsHome() {
        viewModelScope.launch {
            capturingFlow.value = true
            bannerFlow.value = null
            val currentConfig = preferencesRepository.getHomeConfig()
            val locationResult = geofenceManager.captureCurrentLocation()

            locationResult.onSuccess { captured ->
                val perms = readPermissions()
                permissionsFlow.value = perms
                val newConfig = HomeGeofenceConfig(
                    latitude = captured.latitude,
                    longitude = captured.longitude,
                    radiusMeters = currentConfig.radiusMeters,
                    addressLabel = captured.addressLabel,
                    isEnabled = perms.backgroundLocationGranted
                )
                preferencesRepository.saveHomeLocation(
                    latitude = captured.latitude,
                    longitude = captured.longitude,
                    radiusMeters = currentConfig.radiusMeters,
                    addressLabel = captured.addressLabel,
                    enabled = perms.backgroundLocationGranted
                )
                if (perms.backgroundLocationGranted) {
                    val regResult = geofenceManager.registerHomeGeofence(newConfig)
                    bannerFlow.value = regResult.fold(
                        onSuccess = { "Home set to ${captured.addressLabel} & geofence active!" },
                        onFailure = { "Home saved, but geofence failed: ${it.message}" }
                    )
                } else {
                    bannerFlow.value = "Home saved (${captured.addressLabel}). Allow background location to activate radar."
                }
            }.onFailure { err ->
                bannerFlow.value = err.message ?: "Failed to read current location."
            }
            capturingFlow.value = false
        }
    }

    fun updateRadius(radiusMeters: Float) {
        viewModelScope.launch {
            preferencesRepository.updateRadius(radiusMeters)
            val updated = preferencesRepository.getHomeConfig()
            if (updated.hasLocation && updated.isEnabled) {
                geofenceManager.registerHomeGeofence(updated)
            }
        }
    }

    fun toggleGeofenceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val config = preferencesRepository.getHomeConfig()
            if (!config.hasLocation) {
                bannerFlow.value = "Set your Home location first."
                return@launch
            }
            if (enabled) {
                val result = geofenceManager.registerHomeGeofence(config.copy(isEnabled = true))
                result.onSuccess {
                    preferencesRepository.setGeofenceEnabled(true)
                    bannerFlow.value = "Home geofence active."
                }.onFailure { err ->
                    preferencesRepository.setGeofenceEnabled(false)
                    bannerFlow.value = err.message ?: "Could not activate geofence."
                }
            } else {
                geofenceManager.removeHomeGeofence()
                preferencesRepository.setGeofenceEnabled(false)
                bannerFlow.value = "Home geofence paused."
            }
        }
    }

    fun simulateLeaveHome() {
        viewModelScope.launch {
            val summary = geofenceCoordinator.handleGeofenceExit(simulated = true)
            bannerFlow.value = summary
        }
    }

    fun simulateReturnHome() {
        viewModelScope.launch {
            val summary = geofenceCoordinator.handleGeofenceEnter(simulated = true)
            bannerFlow.value = summary
        }
    }

    companion object {
        fun factory(
            groceryRepository: GroceryRepository,
            preferencesRepository: HomePreferencesRepository,
            geofenceManager: HomeGeofenceManager,
            notificationManager: ReminderNotificationManager,
            geofenceCoordinator: GeofenceEventCoordinator
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GeofenceViewModel(
                    groceryRepository = groceryRepository,
                    preferencesRepository = preferencesRepository,
                    geofenceManager = geofenceManager,
                    notificationManager = notificationManager,
                    geofenceCoordinator = geofenceCoordinator
                ) as T
            }
        }
    }
}
