package com.flightylite.app.fcm

import com.flightylite.app.data.FlightAlert
import com.flightylite.app.data.FlightStore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FlightMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val store = FlightStore(applicationContext)
        serviceScope.launch {
            store.saveFcmToken(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data
        val ident = data["ident"]?.trim().orEmpty()
        val alertType = data["alert_type"]?.trim().orEmpty().ifBlank { "update" }
        val title = data["title"]
            ?.takeIf { it.isNotBlank() }
            ?: message.notification?.title
            ?: if (ident.isNotBlank()) "$ident Flight Alert" else "Flighty-Lite Alert"
        val body = data["body"]
            ?.takeIf { it.isNotBlank() }
            ?: message.notification?.body
            ?: "Open Flighty-Lite for updated flight details."
        val timestamp = data["timestamp"]
            ?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val alert = FlightAlert(
            id = message.messageId ?: System.currentTimeMillis().toString(),
            ident = ident,
            alertType = alertType,
            title = title,
            body = body,
            timestamp = timestamp
        )

        val store = FlightStore(applicationContext)
        serviceScope.launch {
            store.appendAlertAndUpdateFlight(
                alert = alert,
                status = data["status"],
                gateOrigin = data["gate_origin"],
                terminalOrigin = data["terminal_origin"],
                estimatedOut = data["estimated_out"],
                estimatedIn = data["estimated_in"],
                registration = data["registration"]
            )
        }

        NotificationHelper.showFlightNotification(
            context = applicationContext,
            title = title,
            body = body,
            ident = ident
        )
    }
}
