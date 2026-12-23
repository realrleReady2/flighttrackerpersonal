package com.flightylite.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

            // Match state by ident:date (backend-poller format), ident_date, or ident
            val stateItem = (if (date.isNotBlank()) stateObj.optJSONObject("$ident:$date") else null)
                ?: (if (date.isNotBlank()) stateObj.optJSONObject("${ident}_$date") else null)
                ?: stateObj.optJSONObject(ident)
                ?: stateObj.optJSONObject(ident.lowercase(Locale.US))

            fun JSONObject?.cleanStr(key: String): String? {
                if (this == null || !has(key) || isNull(key)) return null
                return optString(key, "").trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            }

            val originCode = stateItem.cleanStr("origin")
                ?: stateItem.cleanStr("dep_iata")
                ?: entry.cleanStr("origin")
                ?: "---"
            val destCode = stateItem.cleanStr("destination")
                ?: stateItem.cleanStr("arr_iata")
                ?: entry.cleanStr("destination")
                ?: "---"

            val normalizedOrigin = originCode.trim().uppercase(Locale.US)
            val normalizedDest = destCode.trim().uppercase(Locale.US)
            val originInfo = AirportDirectory.lookup(normalizedOrigin)
            val destInfo = AirportDirectory.lookup(normalizedDest)

            val originCityRaw = stateItem.cleanStr("dep_city")
                ?: entry.cleanStr("dep_city")
            val destCityRaw = stateItem.cleanStr("arr_city")
                ?: entry.cleanStr("arr_city")

            val airline = stateItem.cleanStr("airline_name")
                ?: stateItem.cleanStr("airline")
                ?: entry.cleanStr("airline_name")
                ?: entry.cleanStr("airline")
                ?: inferAirlineFromIdent(ident)

            val rawStatus = stateItem.cleanStr("status")
                ?: entryStatusRaw.ifBlank { null }
            val status = if (rawStatus.isNullOrBlank()) {
                FlightStatus.SCHEDULED
            } else {
                FlightStatus.fromRaw(rawStatus)
            }

            val scheduledOut = formatTimeShort(
                stateItem.cleanStr("scheduled_out")
                    ?: stateItem.cleanStr("dep_time_utc")
            )
            val estimatedOut = formatTimeShort(
                stateItem.cleanStr("estimated_out")
                    ?: stateItem.cleanStr("dep_estimated_utc")
            ).let { if (it == "--:--") scheduledOut else it }

            val scheduledIn = formatTimeShort(
                stateItem.cleanStr("scheduled_in")
                    ?: stateItem.cleanStr("arr_time_utc")
            )
            val estimatedIn = formatTimeShort(
                stateItem.cleanStr("estimated_in")
                    ?: stateItem.cleanStr("arr_estimated_utc")
            ).let { if (it == "--:--") scheduledIn else it }

            val gateOrigin = stateItem.cleanStr("gate_origin")
                ?: stateItem.cleanStr("dep_gate")
                ?: "TBD"
            val terminalOrigin = stateItem.cleanStr("terminal_origin")
                ?: stateItem.cleanStr("dep_terminal")
                ?: "-"
            val gateDest = stateItem.cleanStr("gate_destination")
                ?: stateItem.cleanStr("arr_gate")
                ?: "TBD"
            val terminalDest = stateItem.cleanStr("terminal_destination")
                ?: stateItem.cleanStr("arr_terminal")
                ?: "-"

            val registration = stateItem.cleanStr("registration")
                ?: stateItem.cleanStr("reg_number")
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

    suspend fun addFlightToGitHub(
        ident: String,
        date: String,
        githubToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIdent = ident.trim().uppercase(Locale.US)
            val cleanDate = date.trim()
            val token = githubToken.trim()
            require(cleanIdent.isNotBlank()) { "Flight ident cannot be empty" }
            require(token.isNotBlank()) { "GitHub token is required" }

            val getRequest = Request.Builder()
                .url(GITHUB_CONTENTS_FLIGHTS_URL)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/vnd.github+json")
                .get()
                .build()

            val (currentSha, decodedJson) = client.newCall(getRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("GitHub GET HTTP ${response.code}: ${response.message}")
                }
                val root = JSONObject(body)
                val sha = root.optString("sha").takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing sha in GitHub response")
                val encodedContent = root.optString("content").replace("\n", "").replace("\r", "")
                val decoded = String(Base64.decode(encodedContent, Base64.DEFAULT), Charsets.UTF_8)
                sha to decoded
            }

            val flightsArray = if (decodedJson.isBlank()) JSONArray() else JSONArray(decodedJson)
            var alreadyExists = false
            for (i in 0 until flightsArray.length()) {
                val item = flightsArray.optJSONObject(i) ?: continue
                val existingIdent = item.optString("ident").trim().uppercase(Locale.US)
                val existingDate = item.optString("date").trim()
                if (existingIdent == cleanIdent && existingDate == cleanDate) {
                    alreadyExists = true
                    break
                }
            }

            if (alreadyExists) {
                return@runCatching
            }

            flightsArray.put(
                JSONObject().apply {
                    put("ident", cleanIdent)
                    put("date", cleanDate)
                    put("active", true)
                }
            )

            val updatedJson = flightsArray.toString(2) + "\n"
            val base64Content = Base64.encodeToString(updatedJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

            val payload = JSONObject().apply {
                put("message", "Add $cleanIdent from Flighty-Lite app")
                put("content", base64Content)
                put("sha", currentSha)
            }.toString()

            val putRequest = Request.Builder()
                .url(GITHUB_CONTENTS_FLIGHTS_URL)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/vnd.github+json")
                .put(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(putRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("GitHub PUT HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    suspend fun removeFlightFromGitHub(
        ident: String,
        githubToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIdent = ident.trim().uppercase(Locale.US)
            val token = githubToken.trim()
            require(cleanIdent.isNotBlank()) { "Flight ident cannot be empty" }
            require(token.isNotBlank()) { "GitHub token is required" }

            val getRequest = Request.Builder()
                .url(GITHUB_CONTENTS_FLIGHTS_URL)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/vnd.github+json")
                .get()
                .build()

            val (currentSha, decodedJson) = client.newCall(getRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("GitHub GET HTTP ${response.code}: ${response.message}")
                }
                val root = JSONObject(body)
                val sha = root.optString("sha").takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing sha in GitHub response")
                val encodedContent = root.optString("content").replace("\n", "").replace("\r", "")
                val decoded = String(Base64.decode(encodedContent, Base64.DEFAULT), Charsets.UTF_8)
                sha to decoded
            }

            val flightsArray = if (decodedJson.isBlank()) JSONArray() else JSONArray(decodedJson)
            val updatedArray = JSONArray()
            var removed = false
            for (i in 0 until flightsArray.length()) {
                val item = flightsArray.optJSONObject(i) ?: continue
                val existingIdent = item.optString("ident").trim().uppercase(Locale.US)
                if (existingIdent == cleanIdent) {
                    removed = true
                } else {
                    updatedArray.put(item)
                }
            }

            if (!removed) {
                return@runCatching
            }

            val updatedJson = updatedArray.toString(2) + "\n"
            val base64Content = Base64.encodeToString(updatedJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

            val payload = JSONObject().apply {
                put("message", "Remove $cleanIdent from Flighty-Lite app")
                put("content", base64Content)
                put("sha", currentSha)
            }.toString()

            val putRequest = Request.Builder()
                .url(GITHUB_CONTENTS_FLIGHTS_URL)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/vnd.github+json")
                .put(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(putRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("GitHub PUT HTTP ${response.code}: ${response.message}")
                }
            }
        }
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
        // If timestamp is UTC (ends with Z), convert to device local timezone (e.g., IST)
        if (trimmed.endsWith("Z", ignoreCase = true)) {
            val utcPatterns = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm'Z'")
            for (pattern in utcPatterns) {
                try {
                    val parser = java.text.SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }
                    val date = parser.parse(trimmed)
                    if (date != null) {
                        val formatter = java.text.SimpleDateFormat("HH:mm", Locale.US).apply {
                            timeZone = java.util.TimeZone.getDefault()
                        }
                        return formatter.format(date)
                    }
                } catch (_: Exception) {
                    // try next pattern
                }
            }
        }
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
        private const val GITHUB_CONTENTS_FLIGHTS_URL =
            "https://api.github.com/repos/realrleReady2/flighttrackerpersonal/contents/backend-poller/flights.json"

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
