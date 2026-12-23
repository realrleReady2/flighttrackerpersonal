package com.flightylite.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flightylite.app.data.AeroApiClient
import com.flightylite.app.data.AppSettings
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightAlert
import com.flightylite.app.data.FlightStats
import com.flightylite.app.data.FlightStatus
import com.flightylite.app.data.FlightStore
import com.flightylite.app.data.computeFlightStats
import com.flightylite.app.fcm.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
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

    val activeFlights: StateFlow<List<Flight>> = flights
        .map { list -> list.filterNot { it.isPast } }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    val pastFlights: StateFlow<List<Flight>> = flights
        .map { list -> list.filter { it.isPast } }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    val flightStats: StateFlow<FlightStats> = flights
        .map { list -> computeFlightStats(list) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            FlightStats()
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
        syncFromGitHub()
        viewModelScope.launch {
            store.flightsFlow
                .map { list ->
                    list.filterNot { it.isPast }
                        .sortedWith(
                            compareBy<Flight> {
                                val hasData = it.originCode != "---" && it.scheduledOut != "--:--"
                                if (hasData) 0 else 1
                            }.thenBy {
                                it.date.ifBlank { "9999-99-99" }
                            }.thenBy {
                                it.scheduledOut.takeIf { time -> time != "--:--" && time.isNotBlank() }
                                    ?: "99:99"
                            }
                        )
                        .firstOrNull()
                }
                .collect { firstActiveFlight ->
                    if (firstActiveFlight != null) {
                        NotificationHelper.showLiveFlightActivity(getApplication(), firstActiveFlight)
                    } else {
                        NotificationHelper.dismissLiveFlightActivity(getApplication())
                    }
                }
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
            store.saveSettings(settings.value.copy(aeroApiKey = apiKey.trim()))
            _statusMessage.value = if (apiKey.isBlank()) {
                "AirLabs API key cleared."
            } else {
                "AirLabs API key saved locally."
            }
        }
    }

    fun saveGitHubToken(token: String) {
        viewModelScope.launch {
            store.saveGitHubToken(token)
            _statusMessage.value = if (token.isBlank()) {
                "GitHub sync token cleared."
            } else {
                "GitHub sync token saved locally."
            }
        }
    }

    fun syncFromGitHub() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val synced = runCatching { aeroApiClient.fetchGitHubTrackedFlights() }
                .getOrDefault(emptyList())
            if (synced.isNotEmpty()) {
                store.mergeSyncedFlights(synced)
            }
            _isRefreshing.value = false
        }
    }

    fun addFlightByIdent(ident: String, date: String = "") {
        val cleanIdent = ident.trim().uppercase(Locale.US)
        if (cleanIdent.isBlank()) return
        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val placeholder = Flight(
            ident = cleanIdent,
            airline = AeroApiClient.inferAirlineFromIdent(cleanIdent),
            originCode = "---",
            originCity = "",
            destinationCode = "---",
            destinationCity = "",
            date = date.trim(),
            scheduledOut = "--:--",
            estimatedOut = "--:--",
            scheduledIn = "--:--",
            estimatedIn = "--:--",
            gateOrigin = "TBD",
            terminalOrigin = "-",
            gateDestination = "TBD",
            terminalDestination = "-",
            status = FlightStatus.SCHEDULED,
            registration = "TBD",
            inboundInfo = if (date.isNotBlank()) "Added for $date" else "Added manually",
            progress = 0f,
            lastUpdated = "Added $now"
        )

        viewModelScope.launch {
            val cleanDate = date.trim()
            store.addOrUpdateFlight(placeholder)
            val apiKey = settings.value.aeroApiKey
            if (apiKey.isNotBlank()) {
                aeroApiClient.fetchFlight(cleanIdent, apiKey).onSuccess { enriched ->
                    store.addOrUpdateFlight(
                        enriched.copy(
                            date = cleanDate.ifBlank { enriched.date }
                        )
                    )
                }
            }

            val githubToken = settings.value.githubToken
            if (githubToken.isNotBlank()) {
                aeroApiClient.addFlightToGitHub(cleanIdent, cleanDate, githubToken)
                    .onSuccess {
                        _statusMessage.value = "Added $cleanIdent & synced to GitHub"
                    }
                    .onFailure { error ->
                        val reason = error.message?.take(60) ?: "unknown error"
                        _statusMessage.value = "Added $cleanIdent locally; GitHub sync failed: $reason"
                    }
            } else {
                _statusMessage.value = "Added $cleanIdent."
            }
        }
    }

    fun clearAllAlerts() {
        viewModelScope.launch {
            store.clearAlerts()
            _statusMessage.value = "Alert history cleared."
        }
    }

    fun removeFlight(ident: String) {
        val cleanIdent = ident.trim().uppercase(Locale.US)
        viewModelScope.launch {
            store.removeFlight(cleanIdent)
            val githubToken = settings.value.githubToken
            if (githubToken.isNotBlank()) {
                aeroApiClient.removeFlightFromGitHub(cleanIdent, githubToken)
                    .onSuccess {
                        _statusMessage.value = "Removed $cleanIdent & synced to GitHub."
                    }
                    .onFailure { error ->
                        val reason = error.message?.take(60) ?: "unknown error"
                        _statusMessage.value = "Removed $cleanIdent locally; GitHub sync failed: $reason"
                    }
            } else {
                _statusMessage.value = "Removed $cleanIdent."
            }
        }
    }

    fun refreshAllFlights() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val synced = runCatching { aeroApiClient.fetchGitHubTrackedFlights() }
                .getOrDefault(emptyList())
            if (synced.isNotEmpty()) {
                store.mergeSyncedFlights(synced)
            }

            val apiKey = settings.value.aeroApiKey
            if (apiKey.isBlank()) {
                _isRefreshing.value = false
                _statusMessage.value = if (synced.isNotEmpty()) {
                    "Synced ${synced.size} flight(s) from GitHub."
                } else {
                    "Sync complete. Add an AirLabs API key in Settings for live enrichment."
                }
                return@launch
            }

            val currentFlights = (flights.value + synced)
                .distinctBy { it.ident.uppercase(Locale.US) }
            if (currentFlights.isEmpty()) {
                _isRefreshing.value = false
                _statusMessage.value = "No flights to refresh."
                return@launch
            }

            var updatedCount = 0
            var failedCount = 0
            currentFlights.forEach { flight ->
                val result = aeroApiClient.fetchFlight(flight.ident, apiKey)
                result.onSuccess { updated ->
                    store.addOrUpdateFlight(
                        updated.copy(date = flight.date.ifBlank { updated.date })
                    )
                    updatedCount++
                }.onFailure {
                    failedCount++
                }
            }
            _isRefreshing.value = false
            _statusMessage.value = when {
                failedCount == 0 -> "Synced & refreshed $updatedCount flight(s)."
                updatedCount > 0 -> "Refreshed $updatedCount flight(s), $failedCount failed."
                else -> "GitHub synced (${synced.size}), AirLabs refresh failed."
            }
        }
    }

    fun sendLocalTestNotification() {
        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val targetIdent = flights.value.firstOrNull()?.ident ?: "TEST101"
        val alert = FlightAlert(
            id = "test-${System.currentTimeMillis()}",
            ident = targetIdent,
            alertType = "gate_change",
            title = "Test Alert: $targetIdent Gate Change",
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
