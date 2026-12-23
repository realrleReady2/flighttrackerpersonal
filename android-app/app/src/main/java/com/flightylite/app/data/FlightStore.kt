package com.flightylite.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.flightDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "flightylite_store"
)

class FlightStore(private val context: Context) {

    private object Keys {
        val FLIGHTS_JSON = stringPreferencesKey("flights_json")
        val ALERTS_JSON = stringPreferencesKey("alerts_json")
        val SETTINGS_JSON = stringPreferencesKey("settings_json")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
    }

    val flightsFlow: Flow<List<Flight>> = context.flightDataStore.data.map { prefs ->
        FlightJsonCodec.decodeFlights(prefs[Keys.FLIGHTS_JSON])
    }

    val alertsFlow: Flow<List<FlightAlert>> = context.flightDataStore.data.map { prefs ->
        FlightJsonCodec.decodeAlerts(prefs[Keys.ALERTS_JSON])
    }

    val settingsFlow: Flow<AppSettings> = context.flightDataStore.data.map { prefs ->
        val raw = prefs[Keys.SETTINGS_JSON]
        if (raw.isNullOrBlank()) AppSettings()
        else runCatching { AppSettings.fromJson(JSONObject(raw)) }.getOrDefault(AppSettings())
    }

    val fcmTokenFlow: Flow<String> = context.flightDataStore.data.map { prefs ->
        prefs[Keys.FCM_TOKEN].orEmpty()
    }

    suspend fun saveFlights(flights: List<Flight>) {
        context.flightDataStore.edit { editable ->
            editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(flights)
        }
    }

    suspend fun addOrUpdateFlight(flight: Flight) {
        upsertFlight(flight)
    }

    suspend fun upsertFlight(flight: Flight) {
        context.flightDataStore.edit { editable ->
            val current = FlightJsonCodec.decodeFlights(editable[Keys.FLIGHTS_JSON]).toMutableList()
            val idx = current.indexOfFirst { it.ident.equals(flight.ident, ignoreCase = true) }
            if (idx >= 0) {
                current[idx] = flight
            } else {
                current.add(0, flight)
            }
            editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(current)
        }
    }

    suspend fun removeFlight(ident: String) {
        context.flightDataStore.edit { editable ->
            val current = FlightJsonCodec.decodeFlights(editable[Keys.FLIGHTS_JSON])
                .filterNot { it.ident.equals(ident, ignoreCase = true) }
            editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(current)
        }
    }

    suspend fun mergeSyncedFlights(synced: List<Flight>) {
        if (synced.isEmpty()) return
        context.flightDataStore.edit { editable ->
            val current = FlightJsonCodec.decodeFlights(editable[Keys.FLIGHTS_JSON]).toMutableList()
            for (incoming in synced) {
                val idx = current.indexOfFirst { it.ident.equals(incoming.ident, ignoreCase = true) }
                if (idx >= 0) {
                    val existing = current[idx]
                    current[idx] = existing.copy(
                        airline = incoming.airline.takeIf { it.isNotBlank() && it != "Tracked Flight" }
                            ?: existing.airline,
                        originCode = incoming.originCode.takeIf { it.isNotBlank() && it != "---" }
                            ?: existing.originCode,
                        originCity = incoming.originCity.takeIf { it.isNotBlank() }
                            ?: existing.originCity,
                        destinationCode = incoming.destinationCode.takeIf { it.isNotBlank() && it != "---" }
                            ?: existing.destinationCode,
                        destinationCity = incoming.destinationCity.takeIf { it.isNotBlank() }
                            ?: existing.destinationCity,
                        date = incoming.date.takeIf { it.isNotBlank() } ?: existing.date,
                        scheduledOut = incoming.scheduledOut.takeIf { it.isNotBlank() && it != "--:--" }
                            ?: existing.scheduledOut,
                        estimatedOut = incoming.estimatedOut.takeIf { it.isNotBlank() && it != "--:--" }
                            ?: existing.estimatedOut,
                        scheduledIn = incoming.scheduledIn.takeIf { it.isNotBlank() && it != "--:--" }
                            ?: existing.scheduledIn,
                        estimatedIn = incoming.estimatedIn.takeIf { it.isNotBlank() && it != "--:--" }
                            ?: existing.estimatedIn,
                        gateOrigin = incoming.gateOrigin.takeIf { it.isNotBlank() && it != "TBD" }
                            ?: existing.gateOrigin,
                        terminalOrigin = incoming.terminalOrigin.takeIf { it.isNotBlank() && it != "-" }
                            ?: existing.terminalOrigin,
                        gateDestination = incoming.gateDestination.takeIf { it.isNotBlank() && it != "TBD" }
                            ?: existing.gateDestination,
                        terminalDestination = incoming.terminalDestination.takeIf { it.isNotBlank() && it != "-" }
                            ?: existing.terminalDestination,
                        status = if (incoming.status != FlightStatus.SCHEDULED || existing.status == FlightStatus.SCHEDULED) {
                            incoming.status
                        } else {
                            existing.status
                        },
                        registration = incoming.registration.takeIf { it.isNotBlank() && it != "TBD" }
                            ?: existing.registration,
                        inboundInfo = if (existing.originCode == "---" && incoming.originCode == "---") {
                            incoming.inboundInfo
                        } else {
                            existing.inboundInfo
                        },
                        progress = if (incoming.progress > 0f) incoming.progress else existing.progress,
                        lastUpdated = incoming.lastUpdated,
                        delayMinutes = if (incoming.delayMinutes != 0) incoming.delayMinutes else existing.delayMinutes,
                        distanceKm = if (incoming.distanceKm > 0) incoming.distanceKm else existing.distanceKm,
                        durationMinutes = if (incoming.durationMinutes > 0) incoming.durationMinutes else existing.durationMinutes
                    )
                } else {
                    current.add(incoming)
                }
            }
            editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(current)
        }
    }

    suspend fun clearAlerts() {
        context.flightDataStore.edit { editable ->
            editable[Keys.ALERTS_JSON] = FlightJsonCodec.encodeAlerts(emptyList())
        }
    }

    suspend fun appendAlertAndUpdateFlight(
        alert: FlightAlert,
        status: String? = null,
        gateOrigin: String? = null,
        terminalOrigin: String? = null,
        estimatedOut: String? = null,
        estimatedIn: String? = null,
        registration: String? = null
    ) {
        context.flightDataStore.edit { editable ->
            val alerts = FlightJsonCodec.decodeAlerts(editable[Keys.ALERTS_JSON]).toMutableList()
            alerts.add(0, alert)
            // Keep most recent 100 alerts for compact offline storage.
            editable[Keys.ALERTS_JSON] = FlightJsonCodec.encodeAlerts(alerts.take(100))

            if (alert.ident.isNotBlank()) {
                val flights = FlightJsonCodec.decodeFlights(editable[Keys.FLIGHTS_JSON]).toMutableList()
                val idx = flights.indexOfFirst { it.ident.equals(alert.ident, ignoreCase = true) }
                if (idx >= 0) {
                    val existing = flights[idx]
                    flights[idx] = existing.copy(
                        status = if (!status.isNullOrBlank()) FlightStatus.fromRaw(status) else existing.status,
                        gateOrigin = gateOrigin?.takeIf { it.isNotBlank() } ?: existing.gateOrigin,
                        terminalOrigin = terminalOrigin?.takeIf { it.isNotBlank() } ?: existing.terminalOrigin,
                        estimatedOut = estimatedOut?.takeIf { it.isNotBlank() } ?: existing.estimatedOut,
                        estimatedIn = estimatedIn?.takeIf { it.isNotBlank() } ?: existing.estimatedIn,
                        registration = registration?.takeIf { it.isNotBlank() } ?: existing.registration,
                        lastUpdated = alert.timestamp.ifBlank { "Just now" }
                    )
                } else {
                    flights.add(
                        0,
                        Flight(
                            ident = alert.ident.uppercase(),
                            airline = AeroApiClient.inferAirlineFromIdent(alert.ident),
                            originCode = "---",
                            originCity = "",
                            destinationCode = "---",
                            destinationCity = "",
                            scheduledOut = "--:--",
                            estimatedOut = estimatedOut?.takeIf { it.isNotBlank() } ?: "--:--",
                            scheduledIn = "--:--",
                            estimatedIn = estimatedIn?.takeIf { it.isNotBlank() } ?: "--:--",
                            gateOrigin = gateOrigin?.takeIf { it.isNotBlank() } ?: "TBD",
                            terminalOrigin = terminalOrigin?.takeIf { it.isNotBlank() } ?: "-",
                            gateDestination = "TBD",
                            terminalDestination = "-",
                            status = FlightStatus.fromRaw(status),
                            registration = registration?.takeIf { it.isNotBlank() } ?: "TBD",
                            inboundInfo = alert.body.ifBlank { "Received push update" },
                            progress = 0f,
                            lastUpdated = alert.timestamp.ifBlank { "Just now" }
                        )
                    )
                }
                editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(flights)
            }
        }
    }

    suspend fun saveSettings(settings: AppSettings) {
        context.flightDataStore.edit { editable ->
            editable[Keys.SETTINGS_JSON] = settings.toJson().toString()
        }
    }

    suspend fun saveGitHubToken(token: String) {
        context.flightDataStore.edit { editable ->
            val raw = editable[Keys.SETTINGS_JSON]
            val current = if (raw.isNullOrBlank()) AppSettings()
            else runCatching { AppSettings.fromJson(JSONObject(raw)) }.getOrDefault(AppSettings())
            editable[Keys.SETTINGS_JSON] = current.copy(githubToken = token.trim()).toJson().toString()
        }
    }

    suspend fun saveFcmToken(token: String) {
        context.flightDataStore.edit { editable ->
            editable[Keys.FCM_TOKEN] = token
        }
    }
}
