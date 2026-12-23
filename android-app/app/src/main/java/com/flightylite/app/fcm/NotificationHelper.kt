package com.flightylite.app.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.flightylite.app.MainActivity
import com.flightylite.app.R
import com.flightylite.app.data.Flight
import kotlin.math.roundToInt

object NotificationHelper {
    const val CHANNEL_ID = "flight_alerts"
    const val LIVE_CHANNEL_ID = "live_flight_activity_v2"
    const val EXTRA_FLIGHT_IDENT = "extra_flight_ident"
    private const val LIVE_NOTIFICATION_ID = 42069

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

    private fun ensureLiveChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                LIVE_CHANNEL_ID,
                "Live Flight Activity",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Persistent lock screen card for your active flight"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showLiveFlightActivity(context: Context, flight: Flight) {
        ensureLiveChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FLIGHT_IDENT, flight.ident)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            LIVE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formattedIdent = run {
            val letters = flight.ident.takeWhile { it.isLetter() }
            val digits = flight.ident.drop(letters.length)
            if (letters.isNotBlank() && digits.isNotBlank()) "$letters $digits" else flight.ident
        }
        val airlineSuffix = flight.airline.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        val depTime = flight.estimatedOut.takeIf { it.isNotBlank() && it != "--:--" }
            ?: flight.scheduledOut.ifBlank { "--:--" }
        val arrTime = flight.estimatedIn.takeIf { it.isNotBlank() && it != "--:--" }
            ?: flight.scheduledIn.ifBlank { "--:--" }
        val terminalText = if (flight.terminalOrigin.isNotBlank() && flight.terminalOrigin != "-") {
            "Terminal ${flight.terminalOrigin}"
        } else {
            "Terminal -"
        }
        val gateText = flight.gateOrigin.ifBlank { "TBD" }
        val progressPercent = (flight.progress * 100f).roundToInt().coerceIn(0, 100)

        val compactViews = RemoteViews(context.packageName, R.layout.notification_live_flight_compact).apply {
            setTextViewText(R.id.tv_compact_ident, "$formattedIdent$airlineSuffix")
            setTextViewText(R.id.tv_compact_status, flight.status.label)
            val tShort = if (flight.terminalOrigin.isNotBlank() && flight.terminalOrigin != "-") " · T${flight.terminalOrigin}" else ""
            setTextViewText(R.id.tv_compact_route, "${flight.originCode} $depTime ✈ ${flight.destinationCode} $arrTime$tShort")
        }

        val expandedViews = RemoteViews(context.packageName, R.layout.notification_live_flight).apply {
            setTextViewText(R.id.tv_flight_ident, "$formattedIdent$airlineSuffix")
            setTextViewText(R.id.tv_status, flight.status.label)
            setTextViewText(R.id.tv_origin, "${flight.originCode} $depTime")
            setTextViewText(R.id.tv_dest, "${flight.destinationCode} $arrTime")
            setProgressBar(R.id.progress_flight, 100, progressPercent, false)
            setTextViewText(R.id.tv_gate_banner, "$terminalText · Gate $gateText · ${flight.ident}")
        }

        val notification = NotificationCompat.Builder(context, LIVE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compactViews)
            .setCustomBigContentView(expandedViews)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(LIVE_NOTIFICATION_ID, notification)
    }

    fun dismissLiveFlightActivity(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(LIVE_NOTIFICATION_ID)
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
