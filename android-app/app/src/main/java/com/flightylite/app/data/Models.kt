package com.flightylite.app.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class FlightStatus(val label: String) {
    SCHEDULED("Scheduled"),
    ON_TIME("On Time"),
    DELAYED("Delayed"),
    BOARDING("Boarding"),
    IN_AIR("In Air"),
    LANDED("Landed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): FlightStatus {
            val normalized = raw?.trim()?.lowercase() ?: return SCHEDULED
            return when {
                normalized.contains("cancel") -> CANCELLED
                normalized.contains("delay") -> DELAYED
                normalized.contains("board") -> BOARDING
                normalized.contains("land") || normalized.contains("arriv") -> LANDED
                normalized.contains("air") || normalized.contains("route") || normalized.contains("active") -> IN_AIR
                normalized.contains("on_time") || normalized.contains("on time") || normalized.contains("ontime") -> ON_TIME
                normalized.contains("sched") -> SCHEDULED
                else -> SCHEDULED
            }
        }
    }
}

data class AirportInfo(
    val iata: String,
    val city: String,
    val country: String,
    val lat: Double,
    val lon: Double
)

object AirportDirectory {
    private val airports: Map<String, AirportInfo> = listOf(
        // India
        AirportInfo("BOM", "Mumbai", "India", 19.0896, 72.8656),
        AirportInfo("DEL", "Delhi", "India", 28.5562, 77.1000),
        AirportInfo("BLR", "Bengaluru", "India", 13.1986, 77.7066),
        AirportInfo("HYD", "Hyderabad", "India", 17.2403, 78.4294),
        AirportInfo("MAA", "Chennai", "India", 12.9941, 80.1709),
        AirportInfo("CCU", "Kolkata", "India", 22.6547, 88.4467),
        AirportInfo("GOI", "Goa", "India", 15.3808, 73.8314),
        AirportInfo("GOX", "Goa Mopa", "India", 15.7312, 73.8682),
        AirportInfo("AMD", "Ahmedabad", "India", 23.0772, 72.6347),
        AirportInfo("PNQ", "Pune", "India", 18.5822, 73.9197),
        AirportInfo("COK", "Kochi", "India", 10.1520, 76.4019),
        AirportInfo("JAI", "Jaipur", "India", 26.8242, 75.8122),
        AirportInfo("LKO", "Lucknow", "India", 26.7606, 80.8893),
        AirportInfo("TRV", "Thiruvananthapuram", "India", 8.4821, 76.9201),
        AirportInfo("GAU", "Guwahati", "India", 26.1061, 91.5859),
        AirportInfo("NAG", "Nagpur", "India", 21.0922, 79.0472),
        AirportInfo("IDR", "Indore", "India", 22.7218, 75.8011),
        AirportInfo("IXC", "Chandigarh", "India", 30.6735, 76.7885),
        // North America
        AirportInfo("SFO", "San Francisco", "USA", 37.6213, -122.3790),
        AirportInfo("JFK", "New York", "USA", 40.6413, -73.7781),
        AirportInfo("EWR", "Newark", "USA", 40.6895, -74.1745),
        AirportInfo("LAX", "Los Angeles", "USA", 33.9416, -118.4085),
        AirportInfo("ORD", "Chicago", "USA", 41.9742, -87.9073),
        AirportInfo("IAH", "Houston", "USA", 29.9902, -95.3368),
        AirportInfo("DFW", "Dallas", "USA", 32.8998, -97.0403),
        AirportInfo("ATL", "Atlanta", "USA", 33.6407, -84.4277),
        AirportInfo("BOS", "Boston", "USA", 42.3656, -71.0096),
        AirportInfo("SEA", "Seattle", "USA", 47.4502, -122.3088),
        AirportInfo("MIA", "Miami", "USA", 25.7959, -80.2870),
        AirportInfo("IAD", "Washington", "USA", 38.9531, -77.4565),
        AirportInfo("YYZ", "Toronto", "Canada", 43.6777, -79.6248),
        // Europe
        AirportInfo("LHR", "London", "UK", 51.4700, -0.4543),
        AirportInfo("LGW", "London Gatwick", "UK", 51.1537, -0.1821),
        AirportInfo("CDG", "Paris", "France", 49.0097, 2.5479),
        AirportInfo("FRA", "Frankfurt", "Germany", 50.0379, 8.5622),
        AirportInfo("MUC", "Munich", "Germany", 48.3538, 11.7861),
        AirportInfo("AMS", "Amsterdam", "Netherlands", 52.3105, 4.7683),
        AirportInfo("ZRH", "Zurich", "Switzerland", 47.4582, 8.5555),
        AirportInfo("IST", "Istanbul", "Turkey", 41.2753, 28.7519),
        // Middle East & Asia-Pacific
        AirportInfo("DXB", "Dubai", "UAE", 25.2532, 55.3657),
        AirportInfo("AUH", "Abu Dhabi", "UAE", 24.4330, 54.6511),
        AirportInfo("DOH", "Doha", "Qatar", 25.2731, 51.6081),
        AirportInfo("SIN", "Singapore", "Singapore", 1.3644, 103.9915),
        AirportInfo("BKK", "Bangkok", "Thailand", 13.6900, 100.7501),
        AirportInfo("KUL", "Kuala Lumpur", "Malaysia", 2.7456, 101.7099),
        AirportInfo("HKG", "Hong Kong", "Hong Kong", 22.3080, 113.9185),
        AirportInfo("HND", "Tokyo", "Japan", 35.5494, 139.7798),
        AirportInfo("NRT", "Tokyo Narita", "Japan", 35.7720, 140.3929),
        AirportInfo("ICN", "Seoul", "South Korea", 37.4602, 126.4407),
        AirportInfo("SYD", "Sydney", "Australia", -33.9399, 151.1753),
        AirportInfo("MEL", "Melbourne", "Australia", -37.6690, 144.8410)
    ).associateBy { it.iata }

    fun lookup(iata: String?): AirportInfo? {
        if (iata.isNullOrBlank()) return null
        return airports[iata.trim().uppercase()]
    }

    fun haversineKm(originIata: String?, destIata: String?): Int {
        val origin = lookup(originIata) ?: return 0
        val dest = lookup(destIata) ?: return 0
        if (origin.iata == dest.iata) return 0

        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(dest.lat - origin.lat)
        val dLon = Math.toRadians(dest.lon - origin.lon)
        val lat1 = Math.toRadians(origin.lat)
        val lat2 = Math.toRadians(dest.lat)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (earthRadiusKm * c).roundToInt()
    }
}

data class FlightStats(
    val totalFlights: Int = 0,
    val activeFlights: Int = 0,
    val pastFlights: Int = 0,
    val totalDistanceKm: Int = 0,
    val totalHoursInAir: Double = 0.0,
    val uniqueAirports: Int = 0,
    val uniqueAirlines: Int = 0,
    val uniqueCountries: Int = 0,
    val onTimeCount: Int = 0,
    val delayedCount: Int = 0,
    val earlyCount: Int = 0,
    val onTimePercent: Int = 0,
    val totalDelayMinutes: Int = 0,
    val longestDelayMinutes: Int = 0,
    val averageDelayMinutes: Int = 0,
    val topAirports: List<Pair<String, Int>> = emptyList(),
    val topAirlines: List<Pair<String, Int>> = emptyList()
)

fun computeFlightStats(flights: List<Flight>): FlightStats {
    if (flights.isEmpty()) return FlightStats()

    val pastFlights = flights.count { it.isPast }
    val activeFlights = flights.size - pastFlights

    var totalDistanceKm = 0
    var totalDurationMinutes = 0
    val airportCounts = mutableMapOf<String, Int>()
    val airlineCounts = mutableMapOf<String, Int>()
    val countries = mutableSetOf<String>()

    var onTimeCount = 0
    var delayedCount = 0
    var earlyCount = 0
    var totalDelayMinutes = 0
    var longestDelayMinutes = 0

    for (flight in flights) {
        val distance = if (flight.distanceKm > 0) {
            flight.distanceKm
        } else {
            AirportDirectory.haversineKm(flight.originCode, flight.destinationCode)
        }
        totalDistanceKm += distance

        val duration = if (flight.durationMinutes > 0) {
            flight.durationMinutes
        } else if (distance > 0) {
            // Rough cruise estimate: ~800 km/h + 30 min climb/descent
            ((distance / 800.0) * 60.0 + 30.0).roundToInt()
        } else {
            0
        }
        totalDurationMinutes += duration

        listOf(flight.originCode, flight.destinationCode)
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() && it != "---" }
            .forEach { code ->
                airportCounts[code] = (airportCounts[code] ?: 0) + 1
                AirportDirectory.lookup(code)?.country?.let { countries.add(it) }
            }

        val airlineName = flight.airline.trim()
        if (airlineName.isNotBlank() && airlineName != "Tracked Flight" && airlineName != "Airline") {
            airlineCounts[airlineName] = (airlineCounts[airlineName] ?: 0) + 1
        }

        when {
            flight.delayMinutes > 15 || flight.status == FlightStatus.DELAYED -> {
                delayedCount++
                val d = flight.delayMinutes.coerceAtLeast(0)
                totalDelayMinutes += d
                if (d > longestDelayMinutes) longestDelayMinutes = d
            }
            flight.delayMinutes < 0 -> {
                earlyCount++
            }
            else -> {
                onTimeCount++
            }
        }
    }

    val measuredCount = (onTimeCount + delayedCount + earlyCount).coerceAtLeast(1)
    val onTimePercent = (((onTimeCount + earlyCount).toDouble() / measuredCount) * 100.0).roundToInt()
    val avgDelay = if (delayedCount > 0) totalDelayMinutes / delayedCount else 0

    return FlightStats(
        totalFlights = flights.size,
        activeFlights = activeFlights,
        pastFlights = pastFlights,
        totalDistanceKm = totalDistanceKm,
        totalHoursInAir = totalDurationMinutes / 60.0,
        uniqueAirports = airportCounts.size,
        uniqueAirlines = airlineCounts.size,
        uniqueCountries = countries.size,
        onTimeCount = onTimeCount,
        delayedCount = delayedCount,
        earlyCount = earlyCount,
        onTimePercent = onTimePercent,
        totalDelayMinutes = totalDelayMinutes,
        longestDelayMinutes = longestDelayMinutes,
        averageDelayMinutes = avgDelay,
        topAirports = airportCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value },
        topAirlines = airlineCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }
    )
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
    val originCity: String = "",
    val destinationCode: String,
    val destinationCity: String = "",
    val date: String = "",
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
    val lastUpdated: String,
    val delayMinutes: Int = 0,
    val distanceKm: Int = 0,
    val durationMinutes: Int = 0
) {
    val isPast: Boolean
        get() = status == FlightStatus.LANDED || status == FlightStatus.CANCELLED

    fun toJson(): JSONObject = JSONObject().apply {
        put("ident", ident)
        put("airline", airline)
        put("origin_code", originCode)
        put("origin_city", originCity)
        put("destination_code", destinationCode)
        put("destination_city", destinationCity)
        put("date", date)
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
        put("delay_minutes", delayMinutes)
        put("distance_km", distanceKm)
        put("duration_minutes", durationMinutes)
    }

    companion object {
        fun fromJson(obj: JSONObject): Flight = Flight(
            ident = obj.optString("ident", ""),
            airline = obj.optString("airline", ""),
            originCode = obj.optString("origin_code", ""),
            originCity = obj.optString("origin_city", ""),
            destinationCode = obj.optString("destination_code", ""),
            destinationCity = obj.optString("destination_city", ""),
            date = obj.optString("date", ""),
            scheduledOut = obj.optString("scheduled_out", "--:--"),
            estimatedOut = obj.optString("estimated_out", "--:--"),
            scheduledIn = obj.optString("scheduled_in", "--:--"),
            estimatedIn = obj.optString("estimated_in", "--:--"),
            gateOrigin = obj.optString("gate_origin", "TBD"),
            terminalOrigin = obj.optString("terminal_origin", "-"),
            gateDestination = obj.optString("gate_destination", "TBD"),
            terminalDestination = obj.optString("terminal_destination", "-"),
            status = try {
                FlightStatus.valueOf(obj.optString("status", FlightStatus.SCHEDULED.name))
            } catch (_: Exception) {
                FlightStatus.fromRaw(obj.optString("status"))
            },
            registration = obj.optString("registration", "TBD"),
            inboundInfo = obj.optString("inbound_info", "Tracking inbound aircraft..."),
            progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
            lastUpdated = obj.optString("last_updated", "Just now"),
            delayMinutes = obj.optInt("delay_minutes", 0),
            distanceKm = obj.optInt("distance_km", 0),
            durationMinutes = obj.optInt("duration_minutes", 0)
        )
    }
}

data class AppSettings(
    val aeroApiKey: String = "",
    val githubToken: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("aero_api_key", aeroApiKey)
        put("github_token", githubToken)
    }

    companion object {
        fun fromJson(obj: JSONObject): AppSettings = AppSettings(
            aeroApiKey = obj.optString("aero_api_key", ""),
            githubToken = obj.optString("github_token", "")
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
    val flights: List<Flight> = emptyList()
    val alerts: List<FlightAlert> = emptyList()
}
