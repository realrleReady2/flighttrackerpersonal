package com.flightylite.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightAlert
import com.flightylite.app.data.FlightStatus
import java.util.Locale

private val DetailBg = Color(0xFFF2F2F7)
private val DetailCard = Color(0xFFFFFFFF)
private val DetailInk = Color(0xFF000000)
private val DetailSecondary = Color(0xFF8E8E93)
private val DetailHairline = Color(0xFFE5E5EA)
private val DetailGreen = Color(0xFF34C759)
private val DetailRed = Color(0xFFFF3B30)
private val DetailBlue = Color(0xFF0A84FF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlightDetailScreen(
    flight: Flight?,
    alerts: List<FlightAlert>,
    onBackClick: () -> Unit,
    onDeleteFlight: (String) -> Unit = {}
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    val formattedIdent = remember(flight?.ident) {
        val raw = flight?.ident.orEmpty()
        val letters = raw.takeWhile { it.isLetter() }
        val digits = raw.drop(letters.length)
        if (letters.isNotBlank() && digits.isNotBlank()) "$letters $digits" else raw
    }

    val badgeColor = remember(flight?.status) {
        when (flight?.status) {
            FlightStatus.ON_TIME, FlightStatus.BOARDING -> DetailGreen
            FlightStatus.DELAYED, FlightStatus.CANCELLED -> DetailRed
            FlightStatus.IN_AIR -> DetailBlue
            FlightStatus.LANDED, FlightStatus.SCHEDULED, null -> DetailSecondary
        }
    }

    Scaffold(
        containerColor = DetailBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DetailBg,
                    titleContentColor = DetailInk
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(DetailCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = DetailInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                title = {
                    if (flight != null) {
                        Column {
                            Text(
                                text = formattedIdent,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = DetailInk
                            )
                            Text(
                                text = flight.airline,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = DetailSecondary
                            )
                        }
                    } else {
                        Text(
                            text = "Flight Detail",
                            style = MaterialTheme.typography.titleLarge,
                            color = DetailInk
                        )
                    }
                },
                actions = {
                    if (flight != null) {
                        Box(
                            modifier = Modifier
                                .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = flight.status.label.uppercase(Locale.US),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove flight",
                                tint = DetailRed
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (showDeleteDialog && flight != null) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text("Remove Flight") },
                text = { Text("Remove $formattedIdent from your tracked flights?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteDialog = false
                            onDeleteFlight(flight.ident)
                        }
                    ) {
                        Text("Remove", color = DetailRed, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text("Cancel", color = DetailInk)
                    }
                }
            )
        }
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
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DetailInk
                )
            }
            return@Scaffold
        }

        val originTerm = flight.terminalOrigin.takeIf { it.isNotBlank() && it != "-" }
            ?.let { "T${it.removePrefix("T")}" }
        val destTerm = flight.terminalDestination.takeIf { it.isNotBlank() && it != "-" }
            ?.let { "T${it.removePrefix("T")}" }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Route & Progress Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = DetailCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = flight.originCode,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DetailInk,
                                    letterSpacing = (-1).sp
                                )
                                Text(
                                    text = listOfNotNull(flight.originCity.ifBlank { null }, originTerm)
                                        .joinToString(" · "),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = DetailSecondary
                                )
                            }

                            Icon(
                                imageVector = Icons.Rounded.Flight,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier
                                    .size(26.dp)
                                    .rotate(90f)
                            )

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = flight.destinationCode,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DetailInk,
                                    letterSpacing = (-1).sp
                                )
                                Text(
                                    text = listOfNotNull(flight.destinationCity.ifBlank { null }, destTerm)
                                        .joinToString(" · "),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = DetailSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        LinearProgressIndicator(
                            progress = { flight.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = badgeColor,
                            trackColor = DetailBg
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${(flight.progress * 100).toInt()}% Complete",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DetailInk
                            )
                            Text(
                                text = "Updated ${flight.lastUpdated}",
                                fontSize = 12.sp,
                                color = DetailSecondary
                            )
                        }
                    }
                }
            }

            // Departure / Arrival Timeline
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = DetailCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "TIMELINE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp,
                            color = DetailSecondary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        TimelineRow(
                            code = flight.originCode,
                            label = "Departure",
                            scheduled = flight.scheduledOut,
                            estimated = flight.estimatedOut,
                            gate = listOfNotNull(
                                originTerm,
                                flight.gateOrigin.takeIf { it.isNotBlank() && it != "TBD" }?.let { "Gate $it" }
                            ).joinToString(" · ").ifBlank { "Gate TBD" },
                            accentColor = if (flight.delayMinutes > 0) DetailRed else DetailGreen
                        )
                        HorizontalDivider(
                            color = DetailHairline,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                        TimelineRow(
                            code = flight.destinationCode,
                            label = "Arrival",
                            scheduled = flight.scheduledIn,
                            estimated = flight.estimatedIn,
                            gate = listOfNotNull(
                                destTerm,
                                flight.gateDestination.takeIf { it.isNotBlank() && it != "TBD" }?.let { "Gate $it" }
                            ).joinToString(" · ").ifBlank { "Gate TBD" },
                            accentColor = DetailBlue
                        )
                    }
                }
            }

            // Aircraft & Inbound Info
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = DetailCard
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "AIRCRAFT & INBOUND",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp,
                            color = DetailSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tail Number",
                                fontSize = 14.sp,
                                color = DetailSecondary
                            )
                            Box(
                                modifier = Modifier
                                    .background(DetailBg, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = flight.registration,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DetailInk
                                )
                            }
                        }
                        HorizontalDivider(
                            color = DetailHairline,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Text(
                            text = if (flight.inboundInfo.startsWith("Live ADS-B:")) {
                                "Live Telemetry (adsb.lol)"
                            } else {
                                "Inbound / Status"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = DetailSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = flight.inboundInfo,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (flight.inboundInfo.startsWith("Live ADS-B:")) {
                                DetailBlue
                            } else {
                                DetailInk
                            }
                        )
                    }
                }
            }

            // Alert History Header
            item {
                Text(
                    text = "ALERT HISTORY (${alerts.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    color = DetailSecondary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            if (alerts.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = DetailCard
                    ) {
                        Text(
                            text = "No push alerts received for $formattedIdent yet.",
                            fontSize = 14.sp,
                            color = DetailSecondary,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(alerts, key = { it.id }) { alert ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = DetailCard
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = alert.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DetailInk
                                )
                                Text(
                                    text = alert.timestamp,
                                    fontSize = 12.sp,
                                    color = DetailSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = alert.body,
                                fontSize = 14.sp,
                                color = DetailSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineRow(
    code: String,
    label: String,
    scheduled: String,
    estimated: String,
    gate: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$label · $code",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = DetailInk
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = gate,
                fontSize = 12.sp,
                color = DetailSecondary,
                modifier = Modifier.padding(start = 16.dp)
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = estimated.ifBlank { "--:--" },
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = "Sched ${scheduled.ifBlank { "--:--" }}",
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontSize = 12.sp,
                color = DetailSecondary
            )
        }
    }
}
