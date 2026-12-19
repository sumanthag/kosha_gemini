package com.kosha.grocery.geofence

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.kosha.grocery.KoshaApplication
import com.kosha.grocery.MainActivity
import com.kosha.grocery.R
import com.kosha.grocery.data.preferences.DetectionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object WifiHomeHelper {

    fun cleanSsid(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim().removeSurrounding("\"")
        if (trimmed.isBlank() || trimmed.equals("<unknown ssid>", ignoreCase = true)) {
            return null
        }
        return trimmed
    }

    @Suppress("DEPRECATION")
    fun readCurrentWifiSsid(context: Context): Result<String> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return Result.failure(IllegalStateException("Connectivity service unavailable."))

        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return Result.failure(IllegalStateException("Connect to your Home Wi-Fi first."))
        }

        val fromCaps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cleanSsid((caps.transportInfo as? WifiInfo)?.ssid)
        } else {
            null
        }
        if (fromCaps != null) return Result.success(fromCaps)

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val fromLegacy = cleanSsid(wifiManager?.connectionInfo?.ssid)
        if (fromLegacy != null) return Result.success(fromLegacy)

        return Result.failure(
            IllegalStateException(
                "Android hid the Wi-Fi name. Make sure Precise Location permission AND Device Location toggle are ON."
            )
        )
    }

    fun startMonitor(context: Context): Result<Unit> = runCatching {
        val intent = Intent(context, WifiHomeMonitorService::class.java)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopMonitor(context: Context) {
        val intent = Intent(context, WifiHomeMonitorService::class.java)
        context.stopService(intent)
    }
}

class WifiHomeMonitorService : Service() {

    companion object {
        private const val CHANNEL_ID = "kosha_wifi_radar_monitor"
        private const val SERVICE_NOTIF_ID = 4002
        // Short 10s blip filter to ignore 1-3s router handoffs; actual away wait is handled by WorkManager exit delay (default 5 min)
        private const val DISCONNECT_BLIP_FILTER_MS = 10_000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var debounceJob: Job? = null

    @Volatile
    private var targetHomeSsid: String = ""

    @Volatile
    private var currentlyOnHomeWifi: Boolean = false

    @Volatile
    private var lastLoggedSsid: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? KoshaApplication
        if (app == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Start foreground immediately to satisfy Android 12–17 FGS startup deadline
        startForegroundSafe("Watching Home Wi-Fi")

        serviceScope.launch {
            val config = app.container.homePreferencesRepository.getHomeConfig()
            val shouldMonitor = config.isEnabled &&
                config.hasWifi &&
                (config.detectionMode == DetectionMode.WIFI || config.detectionMode == DetectionMode.BOTH)

            if (!shouldMonitor) {
                app.container.diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "MONITOR_STOPPED",
                    summary = "Wi-Fi monitor stopped (mode=${config.detectionMode.name}, enabled=${config.isEnabled})"
                )
                stopSelf()
                return@launch
            }

            targetHomeSsid = config.homeWifiSsid.trim()
            startForegroundSafe("Watching '$targetHomeSsid'")

            val currentSsid = WifiHomeHelper.readCurrentWifiSsid(this@WifiHomeMonitorService).getOrNull()
            currentlyOnHomeWifi = currentSsid != null && currentSsid.equals(targetHomeSsid, ignoreCase = true)
            lastLoggedSsid = currentSsid

            app.container.diagnosticLogger.log(
                source = "WIFI",
                eventType = "MONITOR_STARTED",
                summary = "Watching Home Wi-Fi '$targetHomeSsid'",
                metadata = "currentSsid=${currentSsid ?: "none"}, onHomeWifi=$currentlyOnHomeWifi, blipFilter=10s"
            )

            registerWifiCallback(app)
        }

        return START_STICKY
    }

    private fun registerWifiCallback(app: KoshaApplication) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        unregisterWifiCallback()

        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    handleCapabilitiesChanged(app, caps)
                }

                override fun onLost(network: Network) {
                    handleWifiLost(app)
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    handleCapabilitiesChanged(app, caps)
                }

                override fun onLost(network: Network) {
                    handleWifiLost(app)
                }
            }
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        runCatching {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }.onFailure { err ->
            serviceScope.launch {
                app.container.diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "CALLBACK_REGISTER_FAIL",
                    summary = "Failed to register Wi-Fi callback: ${err.message}"
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun handleCapabilitiesChanged(app: KoshaApplication, caps: NetworkCapabilities) {
        val fromCaps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiHomeHelper.cleanSsid((caps.transportInfo as? WifiInfo)?.ssid)
        } else {
            null
        }
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val ssid = fromCaps ?: WifiHomeHelper.cleanSsid(wifiManager?.connectionInfo?.ssid)

        if (ssid == null) return

        val matchesHome = targetHomeSsid.isNotBlank() && ssid.equals(targetHomeSsid, ignoreCase = true)
        if (matchesHome) {
            val cancelledDebounce = debounceJob?.isActive == true
            debounceJob?.cancel()
            debounceJob = null

            val wasOnHome = currentlyOnHomeWifi
            currentlyOnHomeWifi = true

            if (cancelledDebounce) {
                serviceScope.launch {
                    app.container.diagnosticLogger.log(
                        source = "WIFI",
                        eventType = "BLIP_IGNORED",
                        summary = "Reconnected to '$ssid' within 10s — brief Wi-Fi blip ignored"
                    )
                }
            } else if (!wasOnHome || lastLoggedSsid != ssid) {
                lastLoggedSsid = ssid
                serviceScope.launch {
                    app.container.diagnosticLogger.log(
                        source = "WIFI",
                        eventType = "HOME_WIFI_CONNECTED",
                        summary = "Connected to Home Wi-Fi '$ssid'"
                    )
                    app.container.geofenceCoordinator.handleReturnHome(
                        sourceLabel = "Wi-Fi",
                        detail = "Connected to '$ssid'"
                    )
                }
            }
        } else if (lastLoggedSsid != ssid) {
            lastLoggedSsid = ssid
            serviceScope.launch {
                app.container.diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "OTHER_WIFI_CONNECTED",
                    summary = "Connected to non-home Wi-Fi '$ssid' (watching '$targetHomeSsid')"
                )
            }
        }
    }

    private fun handleWifiLost(app: KoshaApplication) {
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiRadioEnabled = wifiManager?.isWifiEnabled ?: true

        if (!wifiRadioEnabled) {
            serviceScope.launch {
                app.container.diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "WIFI_RADIO_OFF",
                    summary = "Wi-Fi switch turned off manually — skipped leave-home trigger"
                )
            }
            currentlyOnHomeWifi = false
            return
        }

        if (!currentlyOnHomeWifi) {
            return
        }

        currentlyOnHomeWifi = false
        lastLoggedSsid = null
        debounceJob?.cancel()
        debounceJob = serviceScope.launch {
            app.container.diagnosticLogger.log(
                source = "WIFI",
                eventType = "LOST_BLIP_WAIT",
                summary = "Disconnected from '$targetHomeSsid' — confirming for 10s"
            )
            delay(DISCONNECT_BLIP_FILTER_MS)

            val radioStillOn = wifiManager?.isWifiEnabled ?: true
            if (!currentlyOnHomeWifi && radioStillOn) {
                app.container.diagnosticLogger.log(
                    source = "WIFI",
                    eventType = "EXIT_CONFIRMED",
                    summary = "Off '$targetHomeSsid' for 10s — handing off to exit reminder flow"
                )
                app.container.geofenceCoordinator.handleLeaveHome(
                    sourceLabel = "Wi-Fi",
                    detail = "Disconnected from '$targetHomeSsid'"
                )
            }
        }
    }

    private fun unregisterWifiCallback() {
        val cb = networkCallback ?: return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(cb) }
        networkCallback = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Home Wi-Fi Radar Monitor",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Silent low-priority status shown while Home Wi-Fi detection is active."
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun startForegroundSafe(subtitle: String) {
        val notification = buildMonitorNotification(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                SERVICE_NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(SERVICE_NOTIF_ID, notification)
        }
    }

    private fun buildMonitorNotification(subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            205,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_basket)
            .setContentTitle("Kosha Home Radar")
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    override fun onDestroy() {
        debounceJob?.cancel()
        unregisterWifiCallback()
        serviceScope.cancel()
        super.onDestroy()
    }
}
