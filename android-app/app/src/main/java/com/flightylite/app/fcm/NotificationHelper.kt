package com.flightylite.app.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.flightylite.app.MainActivity
import com.flightylite.app.R

object NotificationHelper {
    const val CHANNEL_ID = "flight_alerts"
    const val EXTRA_FLIGHT_IDENT = "extra_flight_ident"

    // Distinctive double-pulse aviation alert vibration pattern (delay, vibe, pause, vibe, pause, long vibe)
    private val VIBRATION_PATTERN = longArrayOf(0, 220, 120, 220, 120, 400)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_description)
                enableVibration(true)
                vibrationPattern = VIBRATION_PATTERN
                enableLights(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showFlightNotification(
        context: Context,
        title: String,
        body: String,
        ident: String?
    ) {
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!ident.isNullOrBlank()) {
                putExtra(EXTRA_FLIGHT_IDENT, ident)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            (ident ?: title).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVibrate(VIBRATION_PATTERN)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notificationId = ((System.currentTimeMillis() and 0x7FFFFFFF).toInt())
        manager.notify(notificationId, notification)
    }
}
