package com.flightylite.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

    suspend fun seedSampleDataIfEmpty() {
        val prefs = context.flightDataStore.data.first()
        if (prefs[Keys.FLIGHTS_JSON].isNullOrBlank()) {
            context.flightDataStore.edit { editable ->
                editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(SampleData.flights)
                if (editable[Keys.ALERTS_JSON].isNullOrBlank()) {
                    editable[Keys.ALERTS_JSON] = FlightJsonCodec.encodeAlerts(SampleData.alerts)
                }
            }
        }
    }

    suspend fun saveFlights(flights: List<Flight>) {
        context.flightDataStore.edit { editable ->
            editable[Keys.FLIGHTS_JSON] = FlightJsonCodec.encodeFlights(flights)
        }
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
                            airline = "Tracked Flight",
                            originCode = "---",
                            originCity = "Origin",
                            destinationCode = "---",
                            destinationCity = "Destination",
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

    suspend fun saveFcmToken(token: String) {
        context.flightDataStore.edit { editable ->
            editable[Keys.FCM_TOKEN] = token
        }
    }
}
