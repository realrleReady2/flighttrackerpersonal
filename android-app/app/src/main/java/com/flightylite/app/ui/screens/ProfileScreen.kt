package com.flightylite.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.FlightStats
import com.flightylite.app.ui.theme.FlightColors
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    stats: FlightStats,
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Scaffold(
        containerColor = FlightColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FlightColors.Background,
                    titleContentColor = FlightColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = FlightColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "Flighty Passport",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = FlightColors.TextPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                PassportHeroCard(stats = stats)
            }
            item {
                DelayKarmaCard(stats = stats)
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

@Composable
private fun PassportHeroCard(stats: FlightStats) {
    val numberFmt = NumberFormat.getIntegerInstance(Locale.US)
    val distanceFormatted = numberFmt.format(stats.totalDistanceKm)
    val hoursFormatted = String.format(Locale.US, "%.1f", stats.totalHoursInAir)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0E1B2E),
                        Color(0xFF12233C),
                        Color(0xFF0B1320)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFBBF24).copy(alpha = 0.55f),
                        Color(0xFF38BDF8).copy(alpha = 0.45f),
                        Color(0xFF334155)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(20.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFBBF24).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flight,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "FLIGHTY PASSPORT",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp,
                        color = Color(0xFFFDE68A)
                    )
                }

                Box(
                    modifier = Modifier
                        .background(Color(0xFF38BDF8).copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "ALL TIME",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = Color(0xFF7DD3FC)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 3x2 Stat Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                PassportStatCell(
                    label = "FLIGHTS",
                    value = stats.totalFlights.toString(),
                    modifier = Modifier.weight(1f)
                )
                PassportStatCell(
                    label = "DISTANCE (KM)",
                    value = distanceFormatted,
                    modifier = Modifier.weight(1f)
                )
                PassportStatCell(
                    label = "AIR TIME (HRS)",
                    value = hoursFormatted,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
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
                PassportStatCell(
                    label = "COUNTRIES",
                    value = stats.uniqueCountries.toString(),
                    modifier = Modifier.weight(1f)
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
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = FlightColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = FlightColors.TextSecondary
        )
    }
}

@Composable
private fun DelayKarmaCard(stats: FlightStats) {
    val totalMeasured = (stats.earlyCount + stats.onTimeCount + stats.delayedCount).coerceAtLeast(1)
    val earlyFraction = stats.earlyCount.toFloat() / totalMeasured
    val onTimeFraction = stats.onTimeCount.toFloat() / totalMeasured
    val delayedFraction = stats.delayedCount.toFloat() / totalMeasured

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = FlightColors.Surface,
        border = BorderStroke(1.dp, FlightColors.Border)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "DELAY KARMA",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        color = FlightColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (stats.totalFlights > 0) "${stats.onTimePercent}%" else "—",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF10B981)
                    )
                    Text(
                        text = "On-time performance",
                        fontSize = 12.sp,
                        color = FlightColors.TextSecondary
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${stats.earlyCount} Early · ${stats.onTimeCount} On Time · ${stats.delayedCount} Delayed",
                        fontSize = 11.sp,
                        color = FlightColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Segmented progress bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1E293B))
            ) {
                if (earlyFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(earlyFraction)
                            .background(Color(0xFF38BDF8))
                    )
                }
                if (onTimeFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(onTimeFraction)
                            .background(Color(0xFF10B981))
                    )
                }
                if (delayedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(delayedFraction)
                            .background(Color(0xFFEF4444))
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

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

@Composable
private fun DelayMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = FlightColors.TextPrimary
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = FlightColors.TextSecondary
        )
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
        shape = RoundedCornerShape(20.dp),
        color = FlightColors.Surface,
        border = BorderStroke(1.dp, FlightColors.Border)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                color = FlightColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (entries.isEmpty()) {
                Text(
                    text = emptyMessage,
                    fontSize = 13.sp,
                    color = FlightColors.TextSecondary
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
                            color = FlightColors.TextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .background(FlightColors.SurfaceElevated, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$count $unitLabel",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = FlightColors.AccentSky
                            )
                        }
                    }
                    if (index < entries.lastIndex) {
                        HorizontalDivider(color = FlightColors.Border.copy(alpha = 0.6f))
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
