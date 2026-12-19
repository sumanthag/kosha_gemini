package com.kosha.grocery.ui.geofence

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kosha.grocery.data.local.DiagnosticEventEntity
import com.kosha.grocery.data.preferences.DetectionMode
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.preferences.ReminderSessionState
import com.kosha.grocery.data.repository.GroceryRepository
import com.kosha.grocery.diagnostics.DiagnosticLogger
import com.kosha.grocery.geofence.GeofenceEventCoordinator
import com.kosha.grocery.geofence.HomeGeofenceManager
import com.kosha.grocery.geofence.ReminderNotificationManager
import com.kosha.grocery.geofence.WifiHomeHelper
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
    val currentWifiSsid: String? = null,
    val diagnosticEvents: List<DiagnosticEventEntity> = emptyList(),
    val isCapturingLocation: Boolean = false,
    val isLoggingMarker: Boolean = false,
    val statusBanner: String? = null
)

class GeofenceViewModel(
    private val appContext: Context,
    private val groceryRepository: GroceryRepository,
    private val preferencesRepository: HomePreferencesRepository,
    private val geofenceManager: HomeGeofenceManager,
    private val notificationManager: ReminderNotificationManager,
    private val geofenceCoordinator: GeofenceEventCoordinator,
    private val diagnosticLogger: DiagnosticLogger
) : ViewModel() {

    private val permissionsFlow = MutableStateFlow(readPermissions())
    private val currentWifiFlow = MutableStateFlow(readCurrentWifi())
    private val capturingFlow = MutableStateFlow(false)
    private val loggingMarkerFlow = MutableStateFlow(false)
    private val bannerFlow = MutableStateFlow<String?>(null)

    private val metaStateFlow = combine(
        permissionsFlow,
        currentWifiFlow,
        preferencesRepository.permissionGuideSeenFlow,
        capturingFlow,
        loggingMarkerFlow,
        bannerFlow
    ) { arr ->
        MetaState(
            permissions = arr[0] as PermissionStatus,
            currentWifiSsid = arr[1] as String?,
            permissionGuideSeen = arr[2] as Boolean,
            isCapturingLocation = arr[3] as Boolean,
            isLoggingMarker = arr[4] as Boolean,
            statusBanner = arr[5] as String?
        )
    }

    val uiState: StateFlow<GeofenceUiState> = combine(
        preferencesRepository.homeConfigFlow,
        preferencesRepository.reminderSessionFlow,
        groceryRepository.uncheckedCount,
        diagnosticLogger.recentEvents,
        metaStateFlow
    ) { homeConfig, session, pendingCount, events, meta ->
        GeofenceUiState(
            homeConfig = homeConfig,
            session = session,
            pendingItemCount = pendingCount,
            permissions = meta.permissions,
            isOnePlusDevice = geofenceManager.isOnePlusDevice(),
            permissionGuideSeen = meta.permissionGuideSeen,
            currentWifiSsid = meta.currentWifiSsid,
            diagnosticEvents = events,
            isCapturingLocation = meta.isCapturingLocation,
            isLoggingMarker = meta.isLoggingMarker,
            statusBanner = meta.statusBanner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GeofenceUiState(
            permissions = readPermissions(),
            isOnePlusDevice = geofenceManager.isOnePlusDevice(),
            currentWifiSsid = readCurrentWifi()
        )
    )

    private data class MetaState(
        val permissions: PermissionStatus,
        val currentWifiSsid: String?,
        val permissionGuideSeen: Boolean,
        val isCapturingLocation: Boolean,
        val isLoggingMarker: Boolean,
        val statusBanner: String?
    )

    private fun readPermissions(): PermissionStatus = PermissionStatus(
        notificationsGranted = notificationManager.canPostNotifications(),
        fineLocationGranted = geofenceManager.hasFineLocationPermission(),
        backgroundLocationGranted = geofenceManager.hasBackgroundLocationPermission(),
        batteryUnrestricted = geofenceManager.isIgnoringBatteryOptimizations()
    )

    private fun readCurrentWifi(): String? =
        WifiHomeHelper.readCurrentWifiSsid(appContext).getOrNull()

    fun refreshPermissions() {
        val previous = permissionsFlow.value
        val updated = readPermissions()
        permissionsFlow.value = updated
        currentWifiFlow.value = readCurrentWifi()

        // Only re-arm geofence if background location was JUST granted.
        // Never wipe & re-register on every ON_RESUME, as that resets GMS geofence state to UNKNOWN mid-outing.
        val bgLocationNewlyGranted = !previous.backgroundLocationGranted && updated.backgroundLocationGranted
        if (bgLocationNewlyGranted) {
            viewModelScope.launch {
                val config = preferencesRepository.getHomeConfig()
                if (config.isEnabled && config.isConfiguredForActiveMode) {
                    geofenceCoordinator.reconcileDetectionMonitors(config)
                }
            }
        }
    }

    fun markPermissionGuideSeen() {
        viewModelScope.launch {
            preferencesRepository.setPermissionGuideSeen(true)
        }
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun selectDetectionMode(mode: DetectionMode) {
        viewModelScope.launch {
            preferencesRepository.setDetectionMode(mode)
            currentWifiFlow.value = readCurrentWifi()
            val updated = preferencesRepository.getHomeConfig()
            diagnosticLogger.log(
                source = "SYSTEM",
                eventType = "MODE_CHANGED",
                summary = "Switched detection mode to ${mode.label}"
            )
            if (updated.isEnabled) {
                bannerFlow.value = geofenceCoordinator.reconcileDetectionMonitors(updated)
            } else {
                bannerFlow.value = "Mode set to ${mode.label}."
            }
        }
    }

    fun selectExitDelayMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.setExitDelayMinutes(minutes)
            diagnosticLogger.log(
                source = "SYSTEM",
                eventType = "EXIT_DELAY_CHANGED",
                summary = "Exit reminder delay set to ${if (minutes == 0) "Instant" else "$minutes min"}"
            )
            bannerFlow.value = if (minutes == 0) {
                "Reminder will post immediately on exit."
            } else {
                "Reminder will wait $minutes min after leaving home."
            }
        }
    }

    fun captureCurrentWifiAsHome() {
        viewModelScope.launch {
            val result = WifiHomeHelper.readCurrentWifiSsid(appContext)
            result.onSuccess { ssid ->
                currentWifiFlow.value = ssid
                preferencesRepository.saveHomeWifi(ssid = ssid, enabled = true)
                val updated = preferencesRepository.getHomeConfig()
                diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "HOME_WIFI_SAVED",
                    summary = "Saved Home Wi-Fi '$ssid'"
                )
                bannerFlow.value = geofenceCoordinator.reconcileDetectionMonitors(updated)
            }.onFailure { err ->
                bannerFlow.value = err.message ?: "Could not read Wi-Fi network."
            }
        }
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
                val canEnable = perms.backgroundLocationGranted || currentConfig.hasWifi
                preferencesRepository.saveHomeLocation(
                    latitude = captured.latitude,
                    longitude = captured.longitude,
                    radiusMeters = currentConfig.radiusMeters,
                    addressLabel = captured.addressLabel,
                    enabled = canEnable
                )
                val updated = preferencesRepository.getHomeConfig()
                if (canEnable) {
                    bannerFlow.value = geofenceCoordinator.reconcileDetectionMonitors(updated)
                } else {
                    bannerFlow.value = "Home saved (${captured.addressLabel}). Allow background location to arm geofence."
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
            if (updated.isEnabled) {
                geofenceCoordinator.reconcileDetectionMonitors(updated)
            }
        }
    }

    fun toggleGeofenceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val config = preferencesRepository.getHomeConfig()
            if (enabled && !config.isConfiguredForActiveMode) {
                bannerFlow.value = when (config.detectionMode) {
                    DetectionMode.WIFI -> "Save your Home Wi-Fi first."
                    DetectionMode.GEOFENCE -> "Set your Home GPS location first."
                    DetectionMode.BOTH -> "Set Home GPS location or Home Wi-Fi first."
                }
                return@launch
            }
            preferencesRepository.setGeofenceEnabled(enabled)
            val updated = preferencesRepository.getHomeConfig()
            bannerFlow.value = geofenceCoordinator.reconcileDetectionMonitors(updated)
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

    fun logWalkTestMarker(label: String) {
        viewModelScope.launch {
            loggingMarkerFlow.value = true
            geofenceCoordinator.logManualMarker(label)
            bannerFlow.value = "Logged marker: $label"
            loggingMarkerFlow.value = false
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch {
            diagnosticLogger.clearAll()
            bannerFlow.value = "Diagnostic log cleared."
        }
    }

    fun resetForFreshTest() {
        viewModelScope.launch {
            currentWifiFlow.value = readCurrentWifi()
            bannerFlow.value = geofenceCoordinator.resetForFreshFieldTest()
        }
    }

    suspend fun buildDiagnosticReportText(): String {
        val state = uiState.value
        val perms = readPermissions()
        return diagnosticLogger.buildShareableReport(
            homeConfig = state.homeConfig,
            session = state.session,
            pendingItemCount = state.pendingItemCount,
            fineLocGranted = perms.fineLocationGranted,
            bgLocGranted = perms.backgroundLocationGranted,
            notifGranted = perms.notificationsGranted,
            batteryUnrestricted = perms.batteryUnrestricted
        )
    }

    companion object {
        fun factory(
            appContext: Context,
            groceryRepository: GroceryRepository,
            preferencesRepository: HomePreferencesRepository,
            geofenceManager: HomeGeofenceManager,
            notificationManager: ReminderNotificationManager,
            geofenceCoordinator: GeofenceEventCoordinator,
            diagnosticLogger: DiagnosticLogger
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GeofenceViewModel(
                    appContext = appContext,
                    groceryRepository = groceryRepository,
                    preferencesRepository = preferencesRepository,
                    geofenceManager = geofenceManager,
                    notificationManager = notificationManager,
                    geofenceCoordinator = geofenceCoordinator,
                    diagnosticLogger = diagnosticLogger
                ) as T
            }
        }
    }
}
