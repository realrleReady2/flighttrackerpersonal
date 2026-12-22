package com.flightylite.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class FlightStatus(val label: String) {
    ON_TIME("On Time"),
    DELAYED("Delayed"),
    BOARDING("Boarding"),
    IN_AIR("In Air"),
    LANDED("Landed");

    companion object {
        fun fromRaw(raw: String?): FlightStatus {
            val normalized = raw?.trim()?.lowercase() ?: return ON_TIME
            return when {
                normalized.contains("delay") -> DELAYED
                normalized.contains("board") -> BOARDING
                normalized.contains("land") || normalized.contains("arriv") -> LANDED
                normalized.contains("air") || normalized.contains("route") -> IN_AIR
                else -> ON_TIME
            }
        }
    }
}

data class FlightAlert(
    val id: String,
    val ident: String,
    val alertType: String,
    val title: String,
    val body: String,
    val timestamp: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ident", ident)
        put("alert_type", alertType)
        put("title", title)
        put("body", body)
        put("timestamp", timestamp)
    }

    companion object {
        fun fromJson(obj: JSONObject): FlightAlert = FlightAlert(
            id = obj.optString("id", System.currentTimeMillis().toString()),
            ident = obj.optString("ident", ""),
            alertType = obj.optString("alert_type", "update"),
            title = obj.optString("title", "Flight Update"),
            body = obj.optString("body", ""),
            timestamp = obj.optString("timestamp", "")
        )
    }
}

data class Flight(
    val ident: String,
    val airline: String,
    val originCode: String,
    val originCity: String,
    val destinationCode: String,
    val destinationCity: String,
    val scheduledOut: String,
    val estimatedOut: String,
    val scheduledIn: String,
    val estimatedIn: String,
    val gateOrigin: String,
    val terminalOrigin: String,
    val gateDestination: String,
    val terminalDestination: String,
    val status: FlightStatus,
    val registration: String,
    val inboundInfo: String,
    val progress: Float,
    val lastUpdated: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ident", ident)
        put("airline", airline)
        put("origin_code", originCode)
        put("origin_city", originCity)
        put("destination_code", destinationCode)
        put("destination_city", destinationCity)
        put("scheduled_out", scheduledOut)
        put("estimated_out", estimatedOut)
        put("scheduled_in", scheduledIn)
        put("estimated_in", estimatedIn)
        put("gate_origin", gateOrigin)
        put("terminal_origin", terminalOrigin)
        put("gate_destination", gateDestination)
        put("terminal_destination", terminalDestination)
        put("status", status.name)
        put("registration", registration)
        put("inbound_info", inboundInfo)
        put("progress", progress.toDouble())
        put("last_updated", lastUpdated)
    }

    companion object {
        fun fromJson(obj: JSONObject): Flight = Flight(
            ident = obj.optString("ident", ""),
            airline = obj.optString("airline", ""),
            originCode = obj.optString("origin_code", ""),
            originCity = obj.optString("origin_city", ""),
            destinationCode = obj.optString("destination_code", ""),
            destinationCity = obj.optString("destination_city", ""),
            scheduledOut = obj.optString("scheduled_out", "--:--"),
            estimatedOut = obj.optString("estimated_out", "--:--"),
            scheduledIn = obj.optString("scheduled_in", "--:--"),
            estimatedIn = obj.optString("estimated_in", "--:--"),
            gateOrigin = obj.optString("gate_origin", "TBD"),
            terminalOrigin = obj.optString("terminal_origin", "-"),
            gateDestination = obj.optString("gate_destination", "TBD"),
            terminalDestination = obj.optString("terminal_destination", "-"),
            status = try {
                FlightStatus.valueOf(obj.optString("status", FlightStatus.ON_TIME.name))
            } catch (_: Exception) {
                FlightStatus.fromRaw(obj.optString("status"))
            },
            registration = obj.optString("registration", "TBD"),
            inboundInfo = obj.optString("inbound_info", "Tracking inbound aircraft..."),
            progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
            lastUpdated = obj.optString("last_updated", "Just now")
        )
    }
}

data class AppSettings(
    val aeroApiKey: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("aero_api_key", aeroApiKey)
    }

    companion object {
        fun fromJson(obj: JSONObject): AppSettings = AppSettings(
            aeroApiKey = obj.optString("aero_api_key", "")
        )
    }
}

object FlightJsonCodec {
    fun encodeFlights(flights: List<Flight>): String =
        JSONArray().apply { flights.forEach { put(it.toJson()) } }.toString()

    fun decodeFlights(raw: String?): List<Flight> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Flight.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun encodeAlerts(alerts: List<FlightAlert>): String =
        JSONArray().apply { alerts.forEach { put(it.toJson()) } }.toString()

    fun decodeAlerts(raw: String?): List<FlightAlert> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { FlightAlert.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}

object SampleData {
    val flights = listOf(
        Flight(
            ident = "UA142",
            airline = "United Airlines",
            originCode = "SFO",
            originCity = "San Francisco",
            destinationCode = "EWR",
            destinationCity = "Newark",
            scheduledOut = "08:30",
            estimatedOut = "08:30",
            scheduledIn = "16:55",
            estimatedIn = "16:48",
            gateOrigin = "F12",
            terminalOrigin = "3",
            gateDestination = "C104",
            terminalDestination = "C",
            status = FlightStatus.BOARDING,
            registration = "N27503",
            inboundInfo = "Arrived on time from ORD as UA891 (07:10)",
            progress = 0.08f,
            lastUpdated = "2m ago"
        ),
        Flight(
            ident = "DL405",
            airline = "Delta Air Lines",
            originCode = "JFK",
            originCity = "New York",
            destinationCode = "LAX",
            destinationCity = "Los Angeles",
            scheduledOut = "10:15",
            estimatedOut = "10:52",
            scheduledIn = "13:30",
            estimatedIn = "14:04",
            gateOrigin = "B38",
            terminalOrigin = "4",
            gateDestination = "31A",
            terminalDestination = "3",
            status = FlightStatus.DELAYED,
            registration = "N836DN",
            inboundInfo = "Inbound from BOS (DL2108) delayed 32m due to ATC flow",
            progress = 0.0f,
            lastUpdated = "5m ago"
        ),
        Flight(
            ident = "AA100",
            airline = "American Airlines",
            originCode = "DFW",
            originCity = "Dallas",
            destinationCode = "LHR",
            destinationCity = "London",
            scheduledOut = "18:40",
            estimatedOut = "18:40",
            scheduledIn = "09:20",
            estimatedIn = "09:12",
            gateOrigin = "D24",
            terminalOrigin = "D",
            gateDestination = "312",
            terminalDestination = "3",
            status = FlightStatus.ON_TIME,
            registration = "N722AN",
            inboundInfo = "Scheduled inbound arrival from MAD at 16:05",
            progress = 0.0f,
            lastUpdated = "12m ago"
        ),
        Flight(
            ident = "BA117",
            airline = "British Airways",
            originCode = "LHR",
            originCity = "London",
            destinationCode = "JFK",
            destinationCity = "New York",
            scheduledOut = "08:25",
            estimatedOut = "08:28",
            scheduledIn = "11:15",
            estimatedIn = "11:02",
            gateOrigin = "B42",
            terminalOrigin = "5",
            gateDestination = "12",
            terminalDestination = "8",
            status = FlightStatus.LANDED,
            registration = "G-STBO",
            inboundInfo = "Aircraft at gate, baggage claim Belt 4",
            progress = 1.0f,
            lastUpdated = "42m ago"
        )
    )

    val alerts = listOf(
        FlightAlert(
            id = "sample-1",
            ident = "UA142",
            alertType = "boarding",
            title = "UA142 Now Boarding",
            body = "Boarding has begun at Terminal 3, Gate F12.",
            timestamp = "08:05"
        ),
        FlightAlert(
            id = "sample-2",
            ident = "DL405",
            alertType = "delay",
            title = "DL405 Delayed +37m",
            body = "New estimated departure 10:52 (was 10:15). Gate B38.",
            timestamp = "07:50"
        ),
        FlightAlert(
            id = "sample-3",
            ident = "UA142",
            alertType = "gate_change",
            title = "UA142 Gate Changed",
            body = "Departure gate updated from F8 to F12 (Terminal 3).",
            timestamp = "07:22"
        )
    )
}
