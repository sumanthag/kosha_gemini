package com.kosha.grocery.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.koshaPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kosha_home_preferences"
)

enum class DetectionMode(val label: String) {
    GEOFENCE("Geofence"),
    WIFI("Home Wi-Fi"),
    BOTH("Both");

    companion object {
        fun fromNameOrDefault(name: String?): DetectionMode =
            entries.firstOrNull { it.name == name } ?: GEOFENCE
    }
}

data class HomeGeofenceConfig(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Float = 150f,
    val addressLabel: String = "",
    val homeWifiSsid: String = "",
    val detectionMode: DetectionMode = DetectionMode.GEOFENCE,
    val exitDelayMinutes: Int = 5,
    val isEnabled: Boolean = false
) {
    val hasLocation: Boolean get() = latitude != null && longitude != null
    val hasWifi: Boolean get() = homeWifiSsid.isNotBlank()
    val isConfiguredForActiveMode: Boolean
        get() = when (detectionMode) {
            DetectionMode.GEOFENCE -> hasLocation
            DetectionMode.WIFI -> hasWifi
            DetectionMode.BOTH -> hasLocation || hasWifi
        }
}

data class ReminderSessionState(
    val isAwayFromHome: Boolean = false,
    val isExitDelayPending: Boolean = false,
    val isNotificationActive: Boolean = false,
    val isReturnWrapUpPending: Boolean = false,
    val userInteracted: Boolean = false,
    val lastTransitionAtMs: Long = 0L,
    val lastEventSummary: String = "Waiting for home location setup",
    val snoozedUntilMs: Long = 0L
)

class HomePreferencesRepository(private val context: Context) {

    private object Keys {
        val HOME_LAT = doublePreferencesKey("home_lat")
        val HOME_LNG = doublePreferencesKey("home_lng")
        val HOME_RADIUS = floatPreferencesKey("home_radius_meters")
        val HOME_LABEL = stringPreferencesKey("home_address_label")
        val HOME_WIFI_SSID = stringPreferencesKey("home_wifi_ssid")
        val DETECTION_MODE = stringPreferencesKey("detection_mode")
        val EXIT_DELAY_MINUTES = androidx.datastore.preferences.core.intPreferencesKey("exit_delay_minutes")
        val GEOFENCE_ENABLED = booleanPreferencesKey("geofence_enabled")
        val PERMISSION_GUIDE_SEEN = booleanPreferencesKey("permission_guide_seen")

        val IS_AWAY = booleanPreferencesKey("session_is_away")
        val EXIT_DELAY_PENDING = booleanPreferencesKey("session_exit_delay_pending")
        val NOTIF_ACTIVE = booleanPreferencesKey("session_notif_active")
        val RETURN_WRAPUP_PENDING = booleanPreferencesKey("session_return_wrapup_pending")
        val USER_INTERACTED = booleanPreferencesKey("session_user_interacted")
        val LAST_TRANSITION_MS = longPreferencesKey("session_last_transition_ms")
        val LAST_EVENT_SUMMARY = stringPreferencesKey("session_last_event_summary")
        val SNOOZED_UNTIL_MS = longPreferencesKey("session_snoozed_until_ms")
    }

    val homeConfigFlow: Flow<HomeGeofenceConfig> = context.koshaPrefsDataStore.data.map { prefs ->
        HomeGeofenceConfig(
            latitude = prefs[Keys.HOME_LAT],
            longitude = prefs[Keys.HOME_LNG],
            radiusMeters = prefs[Keys.HOME_RADIUS] ?: 150f,
            addressLabel = prefs[Keys.HOME_LABEL].orEmpty(),
            homeWifiSsid = prefs[Keys.HOME_WIFI_SSID].orEmpty(),
            detectionMode = DetectionMode.fromNameOrDefault(prefs[Keys.DETECTION_MODE]),
            exitDelayMinutes = prefs[Keys.EXIT_DELAY_MINUTES] ?: 5,
            isEnabled = prefs[Keys.GEOFENCE_ENABLED] ?: false
        )
    }

    val reminderSessionFlow: Flow<ReminderSessionState> = context.koshaPrefsDataStore.data.map { prefs ->
        ReminderSessionState(
            isAwayFromHome = prefs[Keys.IS_AWAY] ?: false,
            isExitDelayPending = prefs[Keys.EXIT_DELAY_PENDING] ?: false,
            isNotificationActive = prefs[Keys.NOTIF_ACTIVE] ?: false,
            isReturnWrapUpPending = prefs[Keys.RETURN_WRAPUP_PENDING] ?: false,
            userInteracted = prefs[Keys.USER_INTERACTED] ?: false,
            lastTransitionAtMs = prefs[Keys.LAST_TRANSITION_MS] ?: 0L,
            lastEventSummary = prefs[Keys.LAST_EVENT_SUMMARY] ?: "Ready once Home is set",
            snoozedUntilMs = prefs[Keys.SNOOZED_UNTIL_MS] ?: 0L
        )
    }

    val permissionGuideSeenFlow: Flow<Boolean> = context.koshaPrefsDataStore.data.map { prefs ->
        prefs[Keys.PERMISSION_GUIDE_SEEN] ?: false
    }

    suspend fun setPermissionGuideSeen(seen: Boolean) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.PERMISSION_GUIDE_SEEN] = seen
        }
    }

    suspend fun getHomeConfig(): HomeGeofenceConfig = homeConfigFlow.first()

    suspend fun getReminderSession(): ReminderSessionState = reminderSessionFlow.first()

    suspend fun saveHomeLocation(
        latitude: Double,
        longitude: Double,
        radiusMeters: Float,
        addressLabel: String,
        enabled: Boolean
    ) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.HOME_LAT] = latitude
            prefs[Keys.HOME_LNG] = longitude
            prefs[Keys.HOME_RADIUS] = radiusMeters
            prefs[Keys.HOME_LABEL] = addressLabel
            prefs[Keys.GEOFENCE_ENABLED] = enabled
        }
    }

    suspend fun saveHomeWifi(ssid: String, enabled: Boolean) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.HOME_WIFI_SSID] = ssid
            prefs[Keys.GEOFENCE_ENABLED] = enabled
        }
    }

    suspend fun setDetectionMode(mode: DetectionMode) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.DETECTION_MODE] = mode.name
        }
    }

    suspend fun setExitDelayMinutes(minutes: Int) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.EXIT_DELAY_MINUTES] = minutes.coerceIn(0, 30)
        }
    }

    suspend fun updateRadius(radiusMeters: Float) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.HOME_RADIUS] = radiusMeters
        }
    }

    suspend fun setGeofenceEnabled(enabled: Boolean) {
        context.koshaPrefsDataStore.edit { prefs ->
            prefs[Keys.GEOFENCE_ENABLED] = enabled
        }
    }

    suspend fun updateReminderSession(transform: (ReminderSessionState) -> ReminderSessionState) {
        context.koshaPrefsDataStore.edit { prefs ->
            val current = ReminderSessionState(
                isAwayFromHome = prefs[Keys.IS_AWAY] ?: false,
                isExitDelayPending = prefs[Keys.EXIT_DELAY_PENDING] ?: false,
                isNotificationActive = prefs[Keys.NOTIF_ACTIVE] ?: false,
                isReturnWrapUpPending = prefs[Keys.RETURN_WRAPUP_PENDING] ?: false,
                userInteracted = prefs[Keys.USER_INTERACTED] ?: false,
                lastTransitionAtMs = prefs[Keys.LAST_TRANSITION_MS] ?: 0L,
                lastEventSummary = prefs[Keys.LAST_EVENT_SUMMARY] ?: "Ready once Home is set",
                snoozedUntilMs = prefs[Keys.SNOOZED_UNTIL_MS] ?: 0L
            )
            val next = transform(current)
            prefs[Keys.IS_AWAY] = next.isAwayFromHome
            prefs[Keys.EXIT_DELAY_PENDING] = next.isExitDelayPending
            prefs[Keys.NOTIF_ACTIVE] = next.isNotificationActive
            prefs[Keys.RETURN_WRAPUP_PENDING] = next.isReturnWrapUpPending
            prefs[Keys.USER_INTERACTED] = next.userInteracted
            prefs[Keys.LAST_TRANSITION_MS] = next.lastTransitionAtMs
            prefs[Keys.LAST_EVENT_SUMMARY] = next.lastEventSummary
            prefs[Keys.SNOOZED_UNTIL_MS] = next.snoozedUntilMs
        }
    }
}
