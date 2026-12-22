package com.flightylite.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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

    suspend fun fetchFlight(ident: String, apiKey: String): Result<Flight> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedIdent = URLEncoder.encode(ident.trim().uppercase(Locale.US), "UTF-8")
                val encodedKey = URLEncoder.encode(apiKey.trim(), "UTF-8")
                val request = Request.Builder()
                    .url("https://airlabs.co/api/v9/flight?flight_iata=$encodedIdent&api_key=$encodedKey")
                    .addHeader("Accept", "application/json")
                    .get()
                    .build()

                val flight = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("AirLabs HTTP ${response.code}: ${response.message}")
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val item = root.optJSONObject("response")
                        ?: throw IllegalStateException("No flight response returned for $ident")

                    val statusRaw = item.optString("status")
                    val depIata = item.optString("dep_iata").ifBlank { "---" }
                    val arrIata = item.optString("arr_iata").ifBlank { "---" }
                    val depTimeUtc = item.optString("dep_time_utc")
                    val depEstimatedUtc = item.optString("dep_estimated_utc").ifBlank { depTimeUtc }
                    val arrTimeUtc = item.optString("arr_time_utc")
                    val arrEstimatedUtc = item.optString("arr_estimated_utc").ifBlank { arrTimeUtc }
                    val regNumber = item.optString("reg_number").trim()
                    val progress = (item.optDouble("percent", 0.0) / 100.0)
                        .toFloat()
                        .coerceIn(0f, 1f)
                    val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

                    val liveTelemetry = if (regNumber.isNotBlank()) {
                        fetchAdsbLolTelemetry(regNumber)
                    } else {
                        null
                    }

                    Flight(
                        ident = item.optString("flight_iata").ifBlank { ident.trim().uppercase(Locale.US) },
                        airline = item.optString("airline_name")
                            .ifBlank { item.optString("airline_iata", "Airline") },
                        originCode = depIata,
                        originCity = depIata,
                        destinationCode = arrIata,
                        destinationCity = arrIata,
                        scheduledOut = formatAirLabsTime(depTimeUtc),
                        estimatedOut = formatAirLabsTime(depEstimatedUtc),
                        scheduledIn = formatAirLabsTime(arrTimeUtc),
                        estimatedIn = formatAirLabsTime(arrEstimatedUtc),
                        gateOrigin = item.optString("dep_gate").ifBlank { "TBD" },
                        terminalOrigin = item.optString("dep_terminal").ifBlank { "-" },
                        gateDestination = item.optString("arr_gate").ifBlank { "TBD" },
                        terminalDestination = item.optString("arr_terminal").ifBlank { "-" },
                        status = FlightStatus.fromRaw(statusRaw),
                        registration = regNumber.ifBlank { "TBD" },
                        inboundInfo = liveTelemetry ?: "AirLabs live status refreshed",
                        progress = progress,
                        lastUpdated = "Updated $now"
                    )
                }

                flight
            }
        }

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
}
