package com.flightylite.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.flightylite.app.fcm.NotificationHelper
import com.flightylite.app.ui.FlightViewModel
import com.flightylite.app.ui.FlightyLiteNavGraph
import com.flightylite.app.ui.theme.FlightyLiteTheme
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {

    private val viewModel: FlightViewModel by viewModels()

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled gracefully by system */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestPostNotificationsIfNeeded()
        fetchFcmTokenIfConfigured()

        val initialFlightIdent = intent?.getStringExtra(NotificationHelper.EXTRA_FLIGHT_IDENT)

        setContent {
            FlightyLiteTheme {
                FlightyLiteNavGraph(
                    viewModel = viewModel,
                    initialFlightIdent = initialFlightIdent
                )
            }
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun fetchFcmTokenIfConfigured() {
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    viewModel.saveFcmToken(token)
                }
            }
        }
    }
}
