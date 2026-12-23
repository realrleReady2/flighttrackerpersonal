package com.flightylite.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class AeroApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchGitHubTrackedFlights(): List<Flight> = withContext(Dispatchers.IO) {
        val flightsRaw = fetchText(GITHUB_FLIGHTS_URL) ?: return@withContext emptyList()
        val stateRaw = fetchText(GITHUB_STATE_URL)
        val stateObj = stateRaw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

        val flightsArray = runCatching { JSONArray(flightsRaw) }.getOrNull()
            ?: return@withContext emptyList()

        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val result = mutableListOf<Flight>()

        for (i in 0 until flightsArray.length()) {
            val entry = flightsArray.optJSONObject(i) ?: continue
            val ident = entry.optString("ident").trim().uppercase(Locale.US)
            if (ident.isBlank()) continue
            val date = entry.optString("date").trim()
            val entryStatusRaw = entry.optString("status")

            // Match state by ident, or ident_date
            val stateItem = stateObj.optJSONObject(ident)
                ?: (if (date.isNotBlank()) stateObj.optJSONObject("${ident}_$date") else null)
                ?: stateObj.optJSONObject(ident.lowercase(Locale.US))

            val originCode = stateItem?.optString("origin")?.ifBlank { null }
                ?: stateItem?.optString("dep_iata")?.ifBlank { null }
                ?: entry.optString("origin").ifBlank { null }
                ?: "---"
            val destCode = stateItem?.optString("destination")?.ifBlank { null }
                ?: stateItem?.optString("arr_iata")?.ifBlank { null }
                ?: entry.optString("destination").ifBlank { null }
                ?: "---"

            val normalizedOrigin = originCode.trim().uppercase(Locale.US)
            val normalizedDest = destCode.trim().uppercase(Locale.US)
            val originInfo = AirportDirectory.lookup(normalizedOrigin)
            val destInfo = AirportDirectory.lookup(normalizedDest)

            val originCityRaw = stateItem?.optString("dep_city")?.ifBlank { null }
                ?: entry.optString("dep_city").ifBlank { null }
            val destCityRaw = stateItem?.optString("arr_city")?.ifBlank { null }
                ?: entry.optString("arr_city").ifBlank { null }

            val airline = stateItem?.optString("airline_name")?.ifBlank { null }
                ?: stateItem?.optString("airline")?.ifBlank { null }
                ?: entry.optString("airline_name").ifBlank { null }
                ?: entry.optString("airline").ifBlank { null }
                ?: inferAirlineFromIdent(ident)

            val rawStatus = stateItem?.optString("status")?.ifBlank { null }
                ?: entryStatusRaw.ifBlank { null }
            val status = if (rawStatus.isNullOrBlank()) {
                FlightStatus.SCHEDULED
            } else {
                FlightStatus.fromRaw(rawStatus)
            }

            val scheduledOut = formatTimeShort(
                stateItem?.optString("scheduled_out")?.ifBlank { null }
                    ?: stateItem?.optString("dep_time_utc")?.ifBlank { null }
            )
            val estimatedOut = formatTimeShort(
                stateItem?.optString("estimated_out")?.ifBlank { null }
                    ?: stateItem?.optString("dep_estimated_utc")?.ifBlank { null }
            ).let { if (it == "--:--") scheduledOut else it }

            val scheduledIn = formatTimeShort(
                stateItem?.optString("scheduled_in")?.ifBlank { null }
                    ?: stateItem?.optString("arr_time_utc")?.ifBlank { null }
            )
            val estimatedIn = formatTimeShort(
                stateItem?.optString("estimated_in")?.ifBlank { null }
                    ?: stateItem?.optString("arr_estimated_utc")?.ifBlank { null }
            ).let { if (it == "--:--") scheduledIn else it }

            val gateOrigin = stateItem?.optString("gate_origin")?.ifBlank { null }
                ?: stateItem?.optString("dep_gate")?.ifBlank { null }
                ?: "TBD"
            val terminalOrigin = stateItem?.optString("terminal_origin")?.ifBlank { null }
                ?: stateItem?.optString("dep_terminal")?.ifBlank { null }
                ?: "-"
            val gateDest = stateItem?.optString("gate_destination")?.ifBlank { null }
                ?: stateItem?.optString("arr_gate")?.ifBlank { null }
                ?: "TBD"
            val terminalDest = stateItem?.optString("terminal_destination")?.ifBlank { null }
                ?: stateItem?.optString("arr_terminal")?.ifBlank { null }
                ?: "-"

            val registration = stateItem?.optString("registration")?.ifBlank { null }
                ?: stateItem?.optString("reg_number")?.ifBlank { null }
                ?: "TBD"

            val delayMinutes = stateItem?.let { item ->
                when {
                    item.has("delayed") && !item.isNull("delayed") -> item.optInt("delayed", 0)
                    item.has("delay_minutes") && !item.isNull("delay_minutes") -> item.optInt("delay_minutes", 0)
                    item.has("dep_delayed") && !item.isNull("dep_delayed") -> item.optInt("dep_delayed", 0)
                    else -> 0
                }
            } ?: 0

            val durationMinutes = stateItem?.let { item ->
                if (item.has("duration") && !item.isNull("duration")) item.optInt("duration", 0) else 0
            } ?: 0

            val distanceKm = if (normalizedOrigin != "---" && normalizedDest != "---") {
                AirportDirectory.haversineKm(normalizedOrigin, normalizedDest)
            } else {
                0
            }

            val progress = stateItem?.let { item ->
                when {
                    item.has("percent") && !item.isNull("percent") -> {
                        val p = item.optDouble("percent", -1.0)
                        if (p >= 0.0) (p / 100.0).toFloat().coerceIn(0f, 1f) else null
                    }
                    item.has("progress") && !item.isNull("progress") -> {
                        val p = item.optDouble("progress", -1.0)
                        if (p >= 0.0) p.toFloat().coerceIn(0f, 1f) else null
                    }
                    else -> null
                }
            } ?: when (status) {
                FlightStatus.LANDED -> 1f
                FlightStatus.IN_AIR -> 0.5f
                FlightStatus.BOARDING -> 0.05f
                else -> 0f
            }

            val inboundInfo = stateItem?.optString("inbound_info")?.ifBlank { null }
                ?: if (normalizedOrigin == "---" || normalizedDest == "---") {
                    if (date.isNotBlank()) "Scheduled for $date · awaiting route data"
                    else "Synced from tracker · awaiting route data"
                } else {
                    "Synced from tracker"
                }

            result.add(
                Flight(
                    ident = ident,
                    airline = airline,
                    originCode = normalizedOrigin,
                    originCity = originCityRaw ?: originInfo?.city ?: if (normalizedOrigin == "---") "" else normalizedOrigin,
                    destinationCode = normalizedDest,
                    destinationCity = destCityRaw ?: destInfo?.city ?: if (normalizedDest == "---") "" else normalizedDest,
                    date = date,
                    scheduledOut = scheduledOut,
                    estimatedOut = estimatedOut,
                    scheduledIn = scheduledIn,
                    estimatedIn = estimatedIn,
                    gateOrigin = gateOrigin,
                    terminalOrigin = terminalOrigin,
                    gateDestination = gateDest,
                    terminalDestination = terminalDest,
                    status = status,
                    registration = registration,
                    inboundInfo = inboundInfo,
                    progress = progress,
                    lastUpdated = "Synced $now",
                    delayMinutes = delayMinutes,
                    distanceKm = distanceKm,
                    durationMinutes = durationMinutes
                )
            )
        }

        result
    }

    suspend fun fetchFlight(ident: String, apiKey: String): Result<Flight> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedIdent = URLEncoder.encode(ident.trim().uppercase(Locale.US), "UTF-8")
                val encodedKey = URLEncoder.encode(apiKey.trim(), "UTF-8")
                val item = fetchAirlabsFlightItem(encodedIdent, encodedKey, ident)

                val statusRaw = item.optString("status")
                val depIata = item.optString("dep_iata").ifBlank { "---" }.uppercase(Locale.US)
                val arrIata = item.optString("arr_iata").ifBlank { "---" }.uppercase(Locale.US)
                val depTime = item.optString("dep_time")
                    .ifBlank { item.optString("dep_time_utc") }
                val depEstimated = item.optString("dep_actual")
                    .ifBlank { item.optString("dep_estimated") }
                    .ifBlank { item.optString("dep_estimated_utc") }
                    .ifBlank { depTime }
                val arrTime = item.optString("arr_time")
                    .ifBlank { item.optString("arr_time_utc") }
                val arrEstimated = item.optString("arr_actual")
                    .ifBlank { item.optString("arr_estimated") }
                    .ifBlank { item.optString("arr_estimated_utc") }
                    .ifBlank { arrTime }
                val regNumber = item.optString("reg_number").trim()
                val progress = (item.optDouble("percent", 0.0) / 100.0)
                    .toFloat()
                    .coerceIn(0f, 1f)
                val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val delayMinutes = item.optInt("dep_delayed", 0)
                    .let { if (it != 0) it else item.optInt("delayed", 0) }
                val durationMinutes = item.optInt("duration", 0)
                val originInfo = AirportDirectory.lookup(depIata)
                val destInfo = AirportDirectory.lookup(arrIata)
                val depCity = item.optString("dep_city").ifBlank { null }
                val arrCity = item.optString("arr_city").ifBlank { null }

                val liveTelemetry = if (regNumber.isNotBlank()) {
                    fetchAdsbLolTelemetry(regNumber)
                } else {
                    null
                }

                val resolvedIdent = item.optString("flight_iata")
                    .ifBlank { ident.trim().uppercase(Locale.US) }

                Flight(
                    ident = resolvedIdent,
                    airline = item.optString("airline_name")
                        .ifBlank { item.optString("airline_iata").ifBlank { inferAirlineFromIdent(resolvedIdent) } },
                    originCode = depIata,
                    originCity = depCity ?: originInfo?.city ?: if (depIata == "---") "" else depIata,
                    destinationCode = arrIata,
                    destinationCity = arrCity ?: destInfo?.city ?: if (arrIata == "---") "" else arrIata,
                    scheduledOut = formatAirLabsTime(depTime),
                    estimatedOut = formatAirLabsTime(depEstimated),
                    scheduledIn = formatAirLabsTime(arrTime),
                    estimatedIn = formatAirLabsTime(arrEstimated),
                    gateOrigin = item.optString("dep_gate").ifBlank { "TBD" },
                    terminalOrigin = item.optString("dep_terminal").ifBlank { "-" },
                    gateDestination = item.optString("arr_gate").ifBlank { "TBD" },
                    terminalDestination = item.optString("arr_terminal").ifBlank { "-" },
                    status = FlightStatus.fromRaw(statusRaw),
                    registration = regNumber.ifBlank { "TBD" },
                    inboundInfo = liveTelemetry ?: "AirLabs live status refreshed",
                    progress = progress,
                    lastUpdated = "Updated $now",
                    delayMinutes = delayMinutes,
                    distanceKm = AirportDirectory.haversineKm(depIata, arrIata),
                    durationMinutes = durationMinutes
                )
            }
        }

    private fun fetchAirlabsFlightItem(
        encodedIdent: String,
        encodedKey: String,
        ident: String
    ): JSONObject {
        val flightRequest = Request.Builder()
            .url("https://airlabs.co/api/v9/flight?flight_iata=$encodedIdent&api_key=$encodedKey")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        val directItem = client.newCall(flightRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("AirLabs HTTP ${response.code}: ${response.message}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@use null
            val root = JSONObject(body)
            val flightObj = root.optJSONObject("response")
            if (flightObj != null && flightObj.length() > 0) flightObj else null
        }
        if (directItem != null) return directItem

        val schedulesRequest = Request.Builder()
            .url("https://airlabs.co/api/v9/schedules?flight_iata=$encodedIdent&api_key=$encodedKey")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        return client.newCall(schedulesRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("AirLabs schedules HTTP ${response.code}: ${response.message}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) {
                throw IllegalStateException("No flight or schedule response returned for $ident")
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("response")
            val scheduleItem = if (arr != null && arr.length() > 0) {
                arr.optJSONObject(0)
            } else {
                root.optJSONObject("response")
            }
            scheduleItem?.takeIf { it.length() > 0 }
                ?: throw IllegalStateException("No flight or schedule response returned for $ident")
        }
    }

    private fun fetchText(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }.getOrNull()

    private fun fetchAdsbLolTelemetry(registration: String): String? {
        return runCatching {
            val encodedReg = URLEncoder.encode(registration.trim(), "UTF-8")
            val request = Request.Builder()
                .url("https://api.adsb.lol/v2/reg/$encodedReg")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val acArray = root.optJSONArray("ac") ?: return null
                if (acArray.length() == 0) return null

                val ac = acArray.getJSONObject(0)
                val parts = mutableListOf<String>()

                val altRaw = ac.opt("alt_baro")
                when (altRaw) {
                    is Number -> {
                        val formattedAlt = NumberFormat.getIntegerInstance(Locale.US).format(altRaw.toInt())
                        parts.add("$formattedAlt ft")
                    }
                    is String -> if (altRaw.equals("ground", ignoreCase = true)) {
                        parts.add("On ground")
                    }
                }

                if (ac.has("gs") && !ac.isNull("gs")) {
                    val gs = ac.optDouble("gs")
                    if (!gs.isNaN()) {
                        parts.add("${gs.toInt()} kt")
                    }
                }

                val callsign = ac.optString("flight").trim()
                if (parts.isEmpty() && callsign.isBlank()) return null

                buildString {
                    append("Live ADS-B: ")
                    if (parts.isNotEmpty()) {
                        append(parts.joinToString(" · "))
                    } else {
                        append("Signal received")
                    }
                    if (callsign.isNotBlank()) {
                        append(" (Callsign $callsign)")
                    }
                }
            }
        }.getOrNull()
    }

    private fun formatTimeShort(raw: String?): String {
        if (raw.isNullOrBlank()) return "--:--"
        return formatAirLabsTime(raw)
    }

    private fun formatAirLabsTime(raw: String?): String {
        if (raw.isNullOrBlank()) return "--:--"
        val trimmed = raw.trim()
        val sepIndex = trimmed.indexOfFirst { it == 'T' || it == ' ' }
        return if (sepIndex >= 0 && trimmed.length >= sepIndex + 6) {
            trimmed.substring(sepIndex + 1, sepIndex + 6)
        } else {
            trimmed.take(5)
        }
    }

    companion object AirlineLookup {
        private const val GITHUB_FLIGHTS_URL =
            "https://raw.githubusercontent.com/realrleReady2/flighttrackerpersonal/main/backend-poller/flights.json"
        private const val GITHUB_STATE_URL =
            "https://raw.githubusercontent.com/realrleReady2/flighttrackerpersonal/main/backend-poller/state.json"

        fun inferAirlineFromIdent(ident: String): String {
            val prefix = ident.trim().uppercase(Locale.US).take(2)
            return when (prefix) {
                "6E" -> "IndiGo"
                "AI" -> "Air India"
                "UK" -> "Vistara"
                "SG" -> "SpiceJet"
                "QP" -> "Akasa Air"
                "IX" -> "Air India Express"
                "UA" -> "United Airlines"
                "DL" -> "Delta Air Lines"
                "AA" -> "American Airlines"
                "BA" -> "British Airways"
                "EK" -> "Emirates"
                "QR" -> "Qatar Airways"
                "SQ" -> "Singapore Airlines"
                "LH" -> "Lufthansa"
                "AF" -> "Air France"
                "EY" -> "Etihad Airways"
                else -> "Tracked Flight"
            }
        }
    }
}
