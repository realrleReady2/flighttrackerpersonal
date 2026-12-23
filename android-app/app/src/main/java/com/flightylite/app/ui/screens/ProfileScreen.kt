package com.flightylite.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightStats
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PassportPurpleTop = Color(0xFF12082E)
private val PassportPurpleBottom = Color(0xFF1E0B4B)
private val PassportNavy = Color(0xFF0F172A)
private val PassportSlate = Color(0xFF475569)
private val PassportMuted = Color(0xFF64748B)

@Composable
fun ProfileScreen(
    stats: FlightStats,
    flights: List<Flight> = emptyList(),
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var selectedPeriod by remember { mutableStateOf("ALL TIME") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(PassportPurpleTop, PassportPurpleBottom)
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                ProfileTopBar(
                    onBackClick = onBackClick,
                    onOpenSettings = onOpenSettings
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    PeriodPills(
                        selected = selectedPeriod,
                        onSelect = { selectedPeriod = it }
                    )
                }
                item {
                    PassportHeroCard(stats = stats)
                }
                item {
                    DelayCard(stats = stats)
                }
                item {
                    MostFlownAircraftCard(
                        flights = flights,
                        stats = stats
                    )
                }
                item {
                    BreakdownCard(
                        title = "TOP AIRPORTS",
                        emptyMessage = "Track flights with airport codes to see your most visited airports.",
                        entries = stats.topAirports,
                        unitLabel = "flights"
                    )
                }
                item {
                    BreakdownCard(
                        title = "TOP AIRLINES",
                        emptyMessage = "Track flights to see your most flown airlines.",
                        entries = stats.topAirlines,
                        unitLabel = "flights"
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileTopBar(
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularTopButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Close",
            onClick = onBackClick
        )
        Text(
            text = "Flighty Passport",
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        CircularTopButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Settings",
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun CircularTopButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(0.5.dp, Color.White.copy(alpha = 0.20f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PeriodPills(
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf("ALL TIME", "2026").forEach { period ->
            val isSelected = period == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isSelected) Color.White else Color.White.copy(alpha = 0.12f)
                    )
                    .border(
                        0.5.dp,
                        if (isSelected) Color.White else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(999.dp)
                    )
                    .clickable { onSelect(period) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = period,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = if (isSelected) PassportPurpleTop else Color.White.copy(alpha = 0.82f)
                )
            }
        }
    }
}

@Composable
private fun PassportHeroCard(stats: FlightStats) {
    val numberFmt = NumberFormat.getIntegerInstance(Locale.US)
    val distanceFormatted = numberFmt.format(stats.totalDistanceKm)
    val hoursFormatted = String.format(Locale.US, "%.1f", stats.totalHoursInAir)
    val mrzLine1 = ("P<INDFLIGHTY<<PASSPORT" + "<".repeat(48)).take(44)
    val mrzLine2 = (
        "FL${stats.totalFlights.toString().padStart(4, '0')}<<<" +
            "${stats.totalDistanceKm}KM<<<<" +
            "${stats.uniqueAirports}APT" +
            "<".repeat(48)
        ).take(44)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF4C1D95),
                        Color(0xFF2E1065),
                        Color(0xFF1E0B4B)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFE9D5FF).copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.14f),
                        Color(0xFFFDE68A).copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(28.dp)
            )
            .padding(22.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MY FLIGHTY PASSPORT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.6.sp,
                    color = Color.White.copy(alpha = 0.92f)
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Flight,
                        contentDescription = null,
                        tint = Color(0xFFFDE68A),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = "PASSPORT • PASS • PASAPORTE",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp,
                color = Color.White.copy(alpha = 0.75f)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                val w = size.width
                val h = size.height
                val arcPaint1 = Path().apply {
                    moveTo(w * 0.04f, h * 0.85f)
                    quadraticBezierTo(w * 0.30f, h * 0.05f, w * 0.56f, h * 0.70f)
                }
                val arcPaint2 = Path().apply {
                    moveTo(w * 0.28f, h * 0.90f)
                    quadraticBezierTo(w * 0.62f, -h * 0.08f, w * 0.96f, h * 0.68f)
                }
                val arcPaint3 = Path().apply {
                    moveTo(w * 0.08f, h * 0.72f)
                    quadraticBezierTo(w * 0.52f, h * 0.12f, w * 0.88f, h * 0.88f)
                }
                drawPath(arcPaint1, color = Color(0xFFA78BFA).copy(alpha = 0.45f), style = Stroke(width = 2.5f, cap = StrokeCap.Round))
                drawPath(arcPaint2, color = Color(0xFFFDE68A).copy(alpha = 0.55f), style = Stroke(width = 2.5f, cap = StrokeCap.Round))
                drawPath(arcPaint3, color = Color.White.copy(alpha = 0.28f), style = Stroke(width = 1.8f, cap = StrokeCap.Round))
                drawCircle(Color(0xFFFDE68A), radius = 4f, center = Offset(w * 0.04f, h * 0.85f))
                drawCircle(Color.White, radius = 4f, center = Offset(w * 0.56f, h * 0.70f))
                drawCircle(Color(0xFFFDE68A), radius = 4f, center = Offset(w * 0.96f, h * 0.68f))
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = stats.totalFlights.toString(),
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    fontSize = 64.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 64.sp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "FLIGHTS",
                    modifier = Modifier.padding(bottom = 10.dp),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    color = Color.White.copy(alpha = 0.75f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PassportStatCell(
                    label = "FLIGHT DISTANCE",
                    value = "$distanceFormatted km",
                    modifier = Modifier.weight(1f)
                )
                PassportStatCell(
                    label = "FLIGHT TIME",
                    value = "${hoursFormatted}h",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PassportStatCell(
                    label = "AIRPORTS",
                    value = stats.uniqueAirports.toString(),
                    modifier = Modifier.weight(1f)
                )
                PassportStatCell(
                    label = "AIRLINES",
                    value = stats.uniqueAirlines.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Text(
                    text = "$mrzLine1\n$mrzLine2",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.1.sp,
                    lineHeight = 13.sp,
                    color = Color.White.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun PassportStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = TextStyle(fontFeatureSettings = "tnum"),
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = Color.White.copy(alpha = 0.75f)
        )
    }
}

@Composable
private fun DelayCard(stats: FlightStats) {
    val delayHoursText = formatDelayHours(stats.totalDelayMinutes)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF991B1B),
                        Color(0xFF6B0F0F),
                        Color(0xFF450A0A)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color(0xFFFCA5A5).copy(alpha = 0.32f),
                shape = RoundedCornerShape(28.dp)
            )
            .padding(22.dp)
    ) {
        Column {
            Text(
                text = "DELAYS",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                color = Color.White.copy(alpha = 0.75f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = delayHoursText,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    fontSize = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 60.sp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "hours lost from delays",
                    modifier = Modifier.padding(bottom = 11.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DelayMetric(
                    label = "Total Delay",
                    value = formatDuration(stats.totalDelayMinutes),
                    modifier = Modifier.weight(1f)
                )
                DelayMetric(
                    label = "Longest Delay",
                    value = formatDuration(stats.longestDelayMinutes),
                    modifier = Modifier.weight(1f)
                )
                DelayMetric(
                    label = "Average Delay",
                    value = formatDuration(stats.averageDelayMinutes),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun formatDelayHours(minutes: Int): String {
    if (minutes <= 0) return "0h"
    val hours = minutes / 60.0
    val rounded = hours.roundToInt()
    return if (abs(hours - rounded) < 0.05) {
        "${rounded}h"
    } else {
        String.format(Locale.US, "%.1f", hours) + "h"
    }
}

@Composable
private fun DelayMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = TextStyle(fontFeatureSettings = "tnum"),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.75f)
        )
    }
}

@Composable
private fun MostFlownAircraftCard(
    flights: List<Flight>,
    stats: FlightStats
) {
    val topAircraft = remember(flights) {
        flights
            .mapNotNull { flight ->
                flight.registration
                    .trim()
                    .takeIf { it.isNotBlank() && !it.equals("TBD", ignoreCase = true) }
                    ?.uppercase(Locale.US)
            }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
    }
    val fallbackAirline = stats.topAirlines.firstOrNull()
    val title = topAircraft?.key ?: fallbackAirline?.first ?: "—"
    val subtitle = when {
        topAircraft != null -> {
            val count = topAircraft.value
            "$count flight${if (count == 1) "" else "s"} tracked"
        }
        fallbackAirline != null -> {
            val count = fallbackAirline.second
            "Most flown airline · $count flight${if (count == 1) "" else "s"}"
        }
        else -> "Your most flown aircraft will appear here"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF1F5F9),
                        Color(0xFFE2E8F0)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.75f),
                shape = RoundedCornerShape(28.dp)
            )
            .padding(22.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MOST FLOWN AIRCRAFT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                    color = PassportSlate
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(PassportNavy.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Flight,
                        contentDescription = null,
                        tint = PassportNavy,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PassportNavy,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = PassportMuted
            )
        }
    }
}

@Composable
private fun BreakdownCard(
    title: String,
    emptyMessage: String,
    entries: List<Pair<String, Int>>,
    unitLabel: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = Color.White.copy(alpha = 0.62f)
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (entries.isEmpty()) {
                Text(
                    text = emptyMessage,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.62f)
                )
            } else {
                entries.forEachIndexed { index, (name, count) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Box(
                            modifier = Modifier
                                .background(Color.White.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$count $unitLabel",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (index < entries.lastIndex) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    }
                }
            }
        }
    }
}

private fun formatDuration(minutes: Int): String {
    if (minutes <= 0) return "0m"
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
