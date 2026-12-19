package com.kosha.grocery.diagnostics

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.kosha.grocery.BuildConfig
import com.kosha.grocery.data.local.DiagnosticDao
import com.kosha.grocery.data.local.DiagnosticEventEntity
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import com.kosha.grocery.data.preferences.ReminderSessionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiagnosticLogger(
    private val context: Context,
    private val dao: DiagnosticDao
) {
    val isEnabled: Boolean = BuildConfig.ENABLE_FIELD_DIAGNOSTICS

    val recentEvents: Flow<List<DiagnosticEventEntity>> =
        if (isEnabled) dao.observeRecent(120) else flowOf(emptyList())

    suspend fun log(
        source: String,
        eventType: String,
        summary: String,
        metadata: String = ""
    ) {
        if (!isEnabled) return
        val enrichedMeta = buildString {
            if (metadata.isNotBlank()) {
                append(metadata)
                append(" | ")
            }
            append(systemSnapshot())
        }
        dao.insert(
            DiagnosticEventEntity(
                timestampMs = System.currentTimeMillis(),
                source = source,
                eventType = eventType,
                summary = summary,
                metadata = enrichedMeta
            )
        )
        dao.trimOld(300)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    suspend fun buildShareableReport(
        homeConfig: HomeGeofenceConfig,
        session: ReminderSessionState,
        pendingItemCount: Int,
        fineLocGranted: Boolean,
        bgLocGranted: Boolean,
        notifGranted: Boolean,
        batteryUnrestricted: Boolean
    ): String {
        val events = dao.getRecent(200).reversed()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        return buildString {
            appendLine("=== KOSHA FIELD TEST DIAGNOSTIC REPORT ===")
            appendLine("Generated: ${fmt.format(Date())}")
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
            appendLine()
            appendLine("--- Configuration ---")
            appendLine("Detection Mode: ${homeConfig.detectionMode.name}")
            appendLine("Exit Delay: ${homeConfig.exitDelayMinutes} min | Return Wrap-up: 90s -> 60s auto-clear")
            appendLine("Radar Enabled: ${homeConfig.isEnabled}")
            appendLine("Home GPS: ${if (homeConfig.hasLocation) "${homeConfig.latitude}, ${homeConfig.longitude} (radius=${homeConfig.radiusMeters.toInt()}m, label='${homeConfig.addressLabel}')" else "NOT SET"}")
            appendLine("Home Wi-Fi SSID: ${homeConfig.homeWifiSsid.ifBlank { "NOT SET" }}")
            appendLine("Pending Grocery Items: $pendingItemCount")
            appendLine()
            appendLine("--- Permissions & Power ---")
            appendLine("Notifications: $notifGranted | FineLoc: $fineLocGranted | BgLoc: $bgLocGranted | BatteryUnrestricted: $batteryUnrestricted")
            appendLine("System Now: ${systemSnapshot()}")
            appendLine()
            appendLine("--- Session State ---")
            appendLine("isAway=${session.isAwayFromHome}, notifActive=${session.isNotificationActive}, userInteracted=${session.userInteracted}")
            appendLine("Last Summary: ${session.lastEventSummary}")
            appendLine()
            appendLine("--- Event Timeline (${events.size} events, oldest -> newest) ---")
            if (events.isEmpty()) {
                appendLine("(no events captured yet)")
            } else {
                events.forEach { ev ->
                    appendLine("[${fmt.format(Date(ev.timestampMs))}] [${ev.source}] ${ev.eventType}: ${ev.summary}")
                    if (ev.metadata.isNotBlank()) {
                        appendLine("    meta: ${ev.metadata}")
                    }
                }
            }
        }
    }

    private fun systemSnapshot(): String {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val powerSave = pm?.isPowerSaveMode ?: false
        val doze = pm?.isDeviceIdleMode ?: false
        val locOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm?.isLocationEnabled ?: false
        } else {
            true
        }
        return "bat=${pct}%, doze=$doze, pwrSave=$powerSave, locOn=$locOn"
    }
}
