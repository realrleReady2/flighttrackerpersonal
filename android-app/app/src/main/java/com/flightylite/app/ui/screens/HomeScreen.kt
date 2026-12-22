package com.flightylite.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightStatus
import com.flightylite.app.ui.theme.FlightColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    flights: List<Flight>,
    isRefreshing: Boolean,
    statusMessage: String?,
    onDismissMessage: () -> Unit,
    onRefreshClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onFlightClick: (String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onDismissMessage()
        }
    }

    Scaffold(
        containerColor = FlightColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FlightColors.Background,
                    titleContentColor = FlightColors.TextPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = "Flighty-Lite",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Offline-first • ${flights.size} tracked",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshClick, enabled = !isRefreshing) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = FlightColors.AccentSky
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh flights",
                                tint = FlightColors.TextPrimary
                            )
                        }
                    }
                    IconButton(onClick = onSettingsClick) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(flights, key = { it.ident }) { flight ->
                FlightCard(
                    flight = flight,
                    onClick = { onFlightClick(flight.ident) }
                )
            }
        }
    }
}

@Composable
private fun FlightCard(
    flight: Flight,
    onClick: () -> Unit
) {
    val badgeColor = statusColor(flight.status)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = flight.ident,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = flight.airline,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                StatusBadge(text = flight.status.label, color = badgeColor)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = flight.originCode,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = FlightColors.TextPrimary
                    )
                    TimeComparison(
                        scheduled = flight.scheduledOut,
                        estimated = flight.estimatedOut,
                        accent = badgeColor
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Flight,
                        contentDescription = null,
                        tint = FlightColors.AccentSky,
                        modifier = Modifier
                            .size(22.dp)
                            .rotate(90f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "-> ",
                        color = FlightColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = flight.destinationCode,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = FlightColors.TextPrimary
                    )
                    TimeComparison(
                        scheduled = flight.scheduledIn,
                        estimated = flight.estimatedIn,
                        accent = badgeColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoPill("T${flight.terminalOrigin} • Gate ${flight.gateOrigin}")
                    InfoPill(
                        text = flight.registration,
                        monospace = true
                    )
                }
                Text(
                    text = flight.lastUpdated,
                    fontSize = 12.sp,
                    color = FlightColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun TimeComparison(scheduled: String, estimated: String, accent: Color) {
    val isChanged = scheduled != estimated && estimated != "--:--"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = estimated,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isChanged) accent else FlightColors.TextPrimary
        )
        if (isChanged) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "($scheduled)",
                fontSize = 12.sp,
                color = FlightColors.TextSecondary
            )
        }
    }
}

@Composable
fun StatusBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun InfoPill(text: String, monospace: Boolean = false) {
    Box(
        modifier = Modifier
            .background(FlightColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            color = FlightColors.TextPrimary
        )
    }
}

fun statusColor(status: FlightStatus): Color = when (status) {
    FlightStatus.ON_TIME -> FlightColors.OnTime
    FlightStatus.DELAYED -> FlightColors.Delayed
    FlightStatus.BOARDING -> FlightColors.Boarding
    FlightStatus.IN_AIR -> FlightColors.InAir
    FlightStatus.LANDED -> FlightColors.Landed
}
