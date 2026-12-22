package com.flightylite.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flightylite.app.data.AeroApiClient
import com.flightylite.app.data.AppSettings
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightAlert
import com.flightylite.app.data.FlightStore
import com.flightylite.app.fcm.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FlightViewModel(application: Application) : AndroidViewModel(application) {

    private val store = FlightStore(application.applicationContext)
    private val aeroApiClient = AeroApiClient()

    val flights: StateFlow<List<Flight>> = store.flightsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val alerts: StateFlow<List<FlightAlert>> = store.alertsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val settings: StateFlow<AppSettings> = store.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings()
    )

    val fcmToken: StateFlow<String> = store.fcmTokenFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ""
    )

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            store.seedSampleDataIfEmpty()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun saveFcmToken(token: String) {
        viewModelScope.launch {
            store.saveFcmToken(token)
        }
    }

    fun saveAeroApiKey(apiKey: String) {
        viewModelScope.launch {
            store.saveSettings(AppSettings(aeroApiKey = apiKey.trim()))
            _statusMessage.value = if (apiKey.isBlank()) {
                "AirLabs API key cleared."
            } else {
                "AirLabs API key saved locally."
            }
        }
    }

    fun refreshAllFlights() {
        val apiKey = settings.value.aeroApiKey
        if (apiKey.isBlank()) {
            _statusMessage.value = "Add an AirLabs API key in Settings to refresh live data."
            return
        }
        val currentFlights = flights.value
        if (currentFlights.isEmpty()) {
            _statusMessage.value = "No flights to refresh."
            return
        }

        viewModelScope.launch {
            _isRefreshing.value = true
            var updatedCount = 0
            var failedCount = 0
            currentFlights.forEach { flight ->
                val result = aeroApiClient.fetchFlight(flight.ident, apiKey)
                result.onSuccess { updated ->
                    store.upsertFlight(updated)
                    updatedCount++
                }.onFailure {
                    failedCount++
                }
            }
            _isRefreshing.value = false
            _statusMessage.value = when {
                failedCount == 0 -> "Refreshed $updatedCount flight(s) from AirLabs."
                updatedCount > 0 -> "Refreshed $updatedCount flight(s), $failedCount failed."
                else -> "Refresh failed. Check API key or signal."
            }
        }
    }

    fun sendLocalTestNotification() {
        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val alert = FlightAlert(
            id = "test-${System.currentTimeMillis()}",
            ident = "UA142",
            alertType = "gate_change",
            title = "Test Alert: UA142 Gate Change",
            body = "Gate updated to F14 (Terminal 3). Local notification channel verified.",
            timestamp = now
        )
        viewModelScope.launch {
            store.appendAlertAndUpdateFlight(
                alert = alert,
                gateOrigin = "F14",
                terminalOrigin = "3"
            )
            NotificationHelper.showFlightNotification(
                context = getApplication(),
                title = alert.title,
                body = alert.body,
                ident = alert.ident
            )
            _statusMessage.value = "Local test notification sent."
        }
    }
}
