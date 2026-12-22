package com.flightylite.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightAlert
import com.flightylite.app.ui.theme.FlightColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlightDetailScreen(
    flight: Flight?,
    alerts: List<FlightAlert>,
    onBackClick: () -> Unit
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
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = FlightColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = flight?.ident ?: "Flight Detail",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        if (flight == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Flight not found in offline cache.",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            return@Scaffold
        }

        val badgeColor = statusColor(flight.status)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Route & Progress Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = FlightColors.Surface),
                    border = BorderStroke(1.dp, FlightColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = flight.airline,
                                style = MaterialTheme.typography.titleMedium
                            )
                            StatusBadge(text = flight.status.label, color = badgeColor)
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = flight.originCode,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = FlightColors.TextPrimary
                                )
                                Text(text = flight.originCity, style = MaterialTheme.typography.bodyMedium)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = flight.destinationCode,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = FlightColors.TextPrimary
                                )
                                Text(text = flight.destinationCity, style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        LinearProgressIndicator(
                            progress = { flight.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = badgeColor,
                            trackColor = FlightColors.SurfaceElevated
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Progress: ${(flight.progress * 100).toInt()}% • Updated ${flight.lastUpdated}",
                            fontSize = 12.sp,
                            color = FlightColors.TextSecondary
                        )
                    }
                }
            }

            // Departure / Arrival Timeline
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = FlightColors.Surface),
                    border = BorderStroke(1.dp, FlightColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Timeline",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TimelineRow(
                            label = "Departure (${flight.originCode})",
                            scheduled = flight.scheduledOut,
                            estimated = flight.estimatedOut,
                            gate = "T${flight.terminalOrigin} • Gate ${flight.gateOrigin}"
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TimelineRow(
                            label = "Arrival (${flight.destinationCode})",
                            scheduled = flight.scheduledIn,
                            estimated = flight.estimatedIn,
                            gate = "T${flight.terminalDestination} • Gate ${flight.gateDestination}"
                        )
                    }
                }
            }

            // Aircraft & Inbound Info
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = FlightColors.Surface),
                    border = BorderStroke(1.dp, FlightColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Aircraft & Inbound",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Tail Number", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = flight.registration,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = FlightColors.TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (flight.inboundInfo.startsWith("Live ADS-B:")) {
                                "Live Telemetry (adsb.lol)"
                            } else {
                                "Inbound / Status"
                            },
                            fontSize = 12.sp,
                            color = FlightColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = flight.inboundInfo,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (flight.inboundInfo.startsWith("Live ADS-B:")) {
                                FlightColors.AccentSky
                            } else {
                                FlightColors.TextPrimary
                            }
                        )
                    }
                }
            }

            // Alert History
            item {
                Text(
                    text = "Alert History (${alerts.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (alerts.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = FlightColors.Surface),
                        border = BorderStroke(1.dp, FlightColors.Border)
                    ) {
                        Text(
                            text = "No push alerts received for ${flight.ident} yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(alerts, key = { it.id }) { alert ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = FlightColors.Surface),
                        border = BorderStroke(1.dp, FlightColors.Border)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = alert.title,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FlightColors.TextPrimary
                                )
                                Text(
                                    text = alert.timestamp,
                                    fontSize = 12.sp,
                                    color = FlightColors.TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = alert.body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineRow(
    label: String,
    scheduled: String,
    estimated: String,
    gate: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(text = label, fontWeight = FontWeight.SemiBold, color = FlightColors.TextPrimary)
            Text(text = gate, fontSize = 12.sp, color = FlightColors.TextSecondary)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "Est $estimated",
                fontWeight = FontWeight.SemiBold,
                color = FlightColors.AccentSky
            )
            Text(
                text = "Sched $scheduled",
                fontSize = 12.sp,
                color = FlightColors.TextSecondary
            )
        }
    }
}
