package com.kosha.grocery.geofence

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kosha.grocery.MainActivity
import com.kosha.grocery.R
import com.kosha.grocery.data.local.GroceryItemEntity

class ReminderNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "kosha_silent_grocery_reminder"
        const val NOTIFICATION_ID = 4001
        const val EXTRA_FROM_REMINDER = "extra_from_reminder_notification"
        const val ACTION_DISMISSED = "com.kosha.grocery.action.NOTIFICATION_DISMISSED"
        const val ACTION_SNOOZE = "com.kosha.grocery.action.NOTIFICATION_SNOOZE"
    }

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Away-from-Home Grocery Reminder",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Silent reminder shown while you are out with items left on your pantry list. Auto-dismisses when you return home."
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun showSilentReminder(items: List<GroceryItemEntity>): Boolean {
        if (items.isEmpty() || !canPostNotifications()) return false
        ensureChannel()

        val count = items.size
        val title = if (count == 1) {
            "1 grocery item on your list"
        } else {
            "$count grocery items on your list"
        }

        val previewText = items.take(4).joinToString(", ") { item ->
            if (item.quantityLabel != null) "${item.name} (${item.quantityLabel})" else item.name
        } + if (count > 4) " +${count - 4} more" else ""

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_REMINDER, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val deleteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_DISMISSED
        }
        val deletePendingIntent = PendingIntent.getBroadcast(
            context,
            102,
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            103,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(title)
            .setSummaryText("Silent reminder • updates when you're back home")
        items.take(6).forEach { item ->
            val line = if (item.quantityLabel != null) {
                "• ${item.name} — ${item.quantityLabel}"
            } else {
                "• ${item.name}"
            }
            inboxStyle.addLine(line)
        }
        if (count > 6) {
            inboxStyle.addLine("+ ${count - 6} more items")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_basket)
            .setContentTitle(title)
            .setContentText(previewText)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(deletePendingIntent)
            .addAction(0, "Open List", contentPendingIntent)
            .addAction(0, "Snooze 4h", snoozePendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showWelcomeBackWrapUp(
        items: List<GroceryItemEntity>,
        clearDelayLabel: String = "1 min"
    ): Boolean {
        if (items.isEmpty() || !canPostNotifications()) return false
        ensureChannel()

        val count = items.size
        val itemWord = if (count == 1) "item" else "items"
        val title = "Back home · $count $itemWord saved for next time"
        val preview = items.take(4).joinToString(", ") { it.name } +
            if (count > 4) " +${count - 4} more" else ""

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_REMINDER, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            104,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val deleteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_DISMISSED
        }
        val deletePendingIntent = PendingIntent.getBroadcast(
            context,
            105,
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(title)
            .setSummaryText("Clearing automatically in $clearDelayLabel")
        items.take(5).forEach { item ->
            val line = if (item.quantityLabel != null) {
                "• ${item.name} — ${item.quantityLabel}"
            } else {
                "• ${item.name}"
            }
            inboxStyle.addLine(line)
        }
        if (count > 5) {
            inboxStyle.addLine("+ ${count - 5} more saved for next time")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_basket)
            .setContentTitle(title)
            .setContentText("Still unchecked: $preview · clearing in $clearDelayLabel")
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(deletePendingIntent)
            .addAction(0, "Review List", contentPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelReminder() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
