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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.FlightLand
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flightylite.app.data.AirportDirectory
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightStatus
import com.flightylite.app.ui.theme.FlightColors
import java.util.Locale
import kotlin.math.abs

private enum class FlightFilter(val label: String) {
    ALL("All Flights"),
    ACTIVE("Active"),
    PAST("Past")
}

private data class MapPoint(
    val code: String,
    val x: Float,
    val y: Float
)

@Composable
fun HomeScreen(
    flights: List<Flight>,
    activeFlights: List<Flight>,
    pastFlights: List<Flight>,
    isRefreshing: Boolean,
    statusMessage: String?,
    onDismissMessage: () -> Unit,
    onRefreshClick: () -> Unit,
    onAddFlight: (String, String) -> Unit,
    onOpenProfile: () -> Unit,
    onFlightClick: (String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedFilter by remember { mutableStateOf(FlightFilter.ALL) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var isDarkRadarMode by remember { mutableStateOf(false) }
    var showWeatherLayer by remember { mutableStateOf(true) }
    var showAtcLayer by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onDismissMessage()
        }
    }

    val visibleActive = when (selectedFilter) {
        FlightFilter.ALL, FlightFilter.ACTIVE -> activeFlights
        FlightFilter.PAST -> emptyList()
    }
    val visiblePast = when (selectedFilter) {
        FlightFilter.ALL, FlightFilter.PAST -> pastFlights
        FlightFilter.ACTIVE -> emptyList()
    }

    Scaffold(
        containerColor = FlightColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top full-bleed stylized aviation map (~40% height, overlapped by sheet at 34%)
            AviationMapHeader(
                flights = flights,
                isDarkRadarMode = isDarkRadarMode,
                showWeatherLayer = showWeatherLayer,
                showAtcLayer = showAtcLayer,
                onToggleMapStyle = { isDarkRadarMode = !isDarkRadarMode },
                onToggleWeather = { showWeatherLayer = !showWeatherLayer },
                onToggleAtc = { showAtcLayer = !showAtcLayer },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.41f)
                    .align(Alignment.TopCenter)
            )

            // Floating rounded-top "My Flights" sheet overlapping the map
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.65f)
                    .align(Alignment.BottomCenter),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = Color(0xFF0E131B),
                shadowElevation = 16.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                        )
                    }

                    // Header row: "My Flights ▾" + Refresh + Profile Avatar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showFilterMenu = true }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (selectedFilter == FlightFilter.ALL) {
                                        "My Flights"
                                    } else {
                                        selectedFilter.label
                                    },
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                    color = FlightColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Filter flights",
                                    tint = FlightColors.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false },
                                modifier = Modifier.background(FlightColors.SurfaceElevated)
                            ) {
                                FlightFilter.values().forEach { filter ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = filter.label,
                                                color = if (filter == selectedFilter) {
                                                    FlightColors.AccentSky
                                                } else {
                                                    FlightColors.TextPrimary
                                                },
                                                fontWeight = if (filter == selectedFilter) {
                                                    FontWeight.SemiBold
                                                } else {
                                                    FontWeight.Normal
                                                }
                                            )
                                        },
                                        onClick = {
                                            selectedFilter = filter
                                            showFilterMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Refresh circular button
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1B2432))
                                    .border(1.dp, FlightColors.Border, CircleShape)
                                    .clickable(enabled = !isRefreshing, onClick = onRefreshClick),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = FlightColors.AccentSky
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh flights",
                                        tint = FlightColors.TextPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

                            // Profile Avatar circular button
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(Color(0xFF0EA5E9), Color(0xFF2563EB))
                                        )
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                    .clickable(onClick = onOpenProfile),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "Flighty Passport",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Rounded "Search to add flights" pill bar
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .clickable { showAddDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF18202C),
                        border = BorderStroke(1.dp, Color(0xFF263244))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = FlightColors.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Search to add flights",
                                fontSize = 15.sp,
                                color = FlightColors.TextSecondary
                            )
                        }
                    }

                    // Flight sections list
                    if (visibleActive.isEmpty() && visiblePast.isEmpty()) {
                        EmptyFlightsState(
                            onAddClick = { showAddDialog = true },
                            onRefreshClick = onRefreshClick
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (selectedFilter == FlightFilter.ALL || selectedFilter == FlightFilter.ACTIVE) {
                                item(key = "header_active") {
                                    SectionHeader(
                                        title = "ACTIVE FLIGHTS (${activeFlights.size})"
                                    )
                                }
                                if (visibleActive.isEmpty()) {
                                    item(key = "empty_active") {
                                        Text(
                                            text = "No active flights right now.",
                                            color = FlightColors.TextSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                        )
                                    }
                                } else {
                                    items(visibleActive, key = { "active_${it.ident}" }) { flight ->
                                        FlightyRowCard(
                                            flight = flight,
                                            onClick = { onFlightClick(flight.ident) }
                                        )
                                    }
                                }
                            }

                            if (selectedFilter == FlightFilter.ALL || selectedFilter == FlightFilter.PAST) {
                                item(key = "header_past") {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    SectionHeader(
                                        title = "PAST FLIGHTS (${pastFlights.size})"
                                    )
                                }
                                if (visiblePast.isEmpty()) {
                                    item(key = "empty_past") {
                                        Text(
                                            text = "No past flights yet.",
                                            color = FlightColors.TextSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                        )
                                    }
                                } else {
                                    items(visiblePast, key = { "past_${it.ident}" }) { flight ->
                                        FlightyRowCard(
                                            flight = flight,
                                            onClick = { onFlightClick(flight.ident) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddFlightDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { ident, date ->
                onAddFlight(ident, date)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AviationMapHeader(
    flights: List<Flight>,
    isDarkRadarMode: Boolean,
    showWeatherLayer: Boolean,
    showAtcLayer: Boolean,
    onToggleMapStyle: () -> Unit,
    onToggleWeather: () -> Unit,
    onToggleAtc: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgBrush = if (isDarkRadarMode) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF061018), Color(0xFF0A1D29), Color(0xFF0E131B))
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF0F3B57), Color(0xFF135073), Color(0xFF0F293B))
        )
    }

    val routePairs = remember(flights) {
        flights.mapNotNull { flight ->
            val origin = AirportDirectory.lookup(flight.originCode)
            val dest = AirportDirectory.lookup(flight.destinationCode)
            if (origin != null && dest != null) {
                Triple(flight, origin, dest)
            } else {
                null
            }
        }
    }

    Box(
        modifier = modifier.background(bgBrush)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Subtle lat/lon grid
            val gridColor = if (isDarkRadarMode) {
                Color(0xFF1E3A4C).copy(alpha = 0.45f)
            } else {
                Color(0xFF7DD3FC).copy(alpha = 0.16f)
            }
            for (i in 1..6) {
                val x = w * (i / 7f)
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f
                )
            }
            for (i in 1..4) {
                val y = h * (i / 5f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f
                )
            }

            // Optional soft weather cloud blobs
            if (showWeatherLayer) {
                drawCircle(
                    color = Color.White.copy(alpha = if (isDarkRadarMode) 0.05f else 0.10f),
                    radius = w * 0.24f,
                    center = Offset(w * 0.24f, h * 0.34f)
                )
                drawCircle(
                    color = Color(0xFF38BDF8).copy(alpha = if (isDarkRadarMode) 0.08f else 0.11f),
                    radius = w * 0.20f,
                    center = Offset(w * 0.68f, h * 0.28f)
                )
            }

            // Optional ATC radar rings
            if (showAtcLayer) {
                val radarCenter = Offset(w * 0.50f, h * 0.46f)
                listOf(0.14f, 0.26f, 0.38f).forEach { factor ->
                    drawCircle(
                        color = Color(0xFF22C55E).copy(alpha = 0.22f),
                        radius = w * factor,
                        center = radarCenter,
                        style = Stroke(width = 1.4f)
                    )
                }
            }

            // Draw great-circle style curved arcs for tracked flights
            if (routePairs.isNotEmpty()) {
                val lats = routePairs.flatMap { listOf(it.second.lat, it.third.lat) }
                val lons = routePairs.flatMap { listOf(it.second.lon, it.third.lon) }
                val minLat = (lats.minOrNull() ?: 8.0) - 5.0
                val maxLat = (lats.maxOrNull() ?: 32.0) + 5.0
                val minLon = (lons.minOrNull() ?: 68.0) - 8.0
                val maxLon = (lons.maxOrNull() ?: 88.0) + 8.0
                val lonSpan = (maxLon - minLon).coerceAtLeast(10.0)
                val latSpan = (maxLat - minLat).coerceAtLeast(8.0)

                val padX = w * 0.14f
                val padTop = h * 0.20f
                val padBottom = h * 0.22f
                val drawW = (w - padX * 2f).coerceAtLeast(1f)
                val drawH = (h - padTop - padBottom).coerceAtLeast(1f)

                fun project(lat: Double, lon: Double): Offset {
                    val nx = ((lon - minLon) / lonSpan).toFloat().coerceIn(0f, 1f)
                    val ny = (1.0 - (lat - minLat) / latSpan).toFloat().coerceIn(0f, 1f)
                    return Offset(padX + nx * drawW, padTop + ny * drawH)
                }

                routePairs.forEach { (flight, origin, dest) ->
                    val start = project(origin.lat, origin.lon)
                    val end = project(dest.lat, dest.lon)
                    val midX = (start.x + end.x) / 2f
                    val dist = kotlin.math.hypot(
                        (end.x - start.x).toDouble(),
                        (end.y - start.y).toDouble()
                    ).toFloat()
                    val control = Offset(midX, minOf(start.y, end.y) - dist * 0.28f)

                    val arcColor = when {
                        flight.status == FlightStatus.DELAYED -> Color(0xFFF59E0B)
                        flight.isPast -> Color(0xFF94A3B8)
                        else -> Color(0xFF38BDF8)
                    }

                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        quadraticBezierTo(control.x, control.y, end.x, end.y)
                    }

                    // Glow stroke
                    drawPath(
                        path = path,
                        color = arcColor.copy(alpha = 0.28f),
                        style = Stroke(width = 8f, cap = StrokeCap.Round)
                    )
                    // Main dashed arc
                    drawPath(
                        path = path,
                        color = arcColor,
                        style = Stroke(
                            width = 3f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        )
                    )

                    // Origin & Destination glowing dots
                    listOf(start, end).forEach { pt ->
                        drawCircle(color = arcColor.copy(alpha = 0.30f), radius = 14f, center = pt)
                        drawCircle(color = Color.White, radius = 5.5f, center = pt)
                        drawCircle(color = arcColor, radius = 3.2f, center = pt)
                    }
                }
            } else {
                // Ambient decorative route arc when no coordinates are available yet
                val p1 = Offset(w * 0.22f, h * 0.62f)
                val p2 = Offset(w * 0.72f, h * 0.30f)
                val ctrl = Offset(w * 0.42f, h * 0.16f)
                val path = Path().apply {
                    moveTo(p1.x, p1.y)
                    quadraticBezierTo(ctrl.x, ctrl.y, p2.x, p2.y)
                }
                drawPath(
                    path = path,
                    color = Color(0xFF38BDF8).copy(alpha = 0.38f),
                    style = Stroke(
                        width = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )
                )
                drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.3f), radius = 12f, center = p1)
                drawCircle(color = Color.White, radius = 4.5f, center = p1)
                drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.3f), radius = 12f, center = p2)
                drawCircle(color = Color.White, radius = 4.5f, center = p2)
            }
        }

        // Airport IATA label chips positioned lightly over map
        val labelPoints = remember(flights) {
            val unique = flights
                .flatMap { listOf(it.originCode, it.destinationCode) }
                .map { it.trim().uppercase(Locale.US) }
                .filter { AirportDirectory.lookup(it) != null }
                .distinct()
                .take(4)
            unique.mapIndexed { idx, code ->
                when (idx) {
                    0 -> MapPoint(code, 0.14f, 0.54f)
                    1 -> MapPoint(code, 0.64f, 0.24f)
                    2 -> MapPoint(code, 0.40f, 0.64f)
                    else -> MapPoint(code, 0.74f, 0.56f)
                }
            }
        }

        labelPoints.forEach { point ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = (point.x * 320).dp,
                        top = (point.y * 210).dp
                    )
                    .background(Color(0xFF0B0F14).copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                    .border(0.5.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = point.code,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 0.6.sp
                )
            }
        }

        // Top-right frosted circular map control pills (Flighty style)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapControlPill(
                icon = Icons.Rounded.Public,
                contentDescription = "Toggle map style",
                isActive = isDarkRadarMode,
                onClick = onToggleMapStyle
            )
            MapControlPill(
                icon = Icons.Rounded.Layers,
                contentDescription = "Toggle weather layer",
                isActive = showWeatherLayer,
                onClick = onToggleWeather
            )
            MapControlPill(
                icon = Icons.Rounded.Sensors,
                contentDescription = "Toggle radar rings",
                isActive = showAtcLayer,
                onClick = onToggleAtc
            )
        }
    }
}

@Composable
private fun MapControlPill(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                if (isActive) {
                    Color(0xFF38BDF8).copy(alpha = 0.28f)
                } else {
                    Color(0xFF0B0F14).copy(alpha = 0.52f)
                }
            )
            .border(
                width = 1.dp,
                color = if (isActive) {
                    Color(0xFF38BDF8).copy(alpha = 0.70f)
                } else {
                    Color.White.copy(alpha = 0.22f)
                },
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isActive) Color(0xFFBAE6FD) else Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.1.sp,
        color = FlightColors.TextSecondary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
    )
}

@Composable
private fun FlightyRowCard(
    flight: Flight,
    onClick: () -> Unit
) {
    val countdownPair = remember(flight) { countdownDisplay(flight) }
    val deltaPair = remember(flight) { departureDeltaDisplay(flight) }
    val airlineCode = remember(flight.ident) {
        flight.ident.takeWhile { it.isLetter() }.ifBlank { "FL" }
    }
    val flightNumberDisplay = remember(flight.ident) {
        val letters = flight.ident.takeWhile { it.isLetter() }
        val digits = flight.ident.drop(letters.length)
        if (letters.isNotBlank() && digits.isNotBlank()) "$letters $digits" else flight.ident
    }

    val originCity = flight.originCity.ifBlank {
        AirportDirectory.lookup(flight.originCode)?.city.orEmpty()
    }
    val destCity = flight.destinationCity.ifBlank {
        AirportDirectory.lookup(flight.destinationCode)?.city.orEmpty()
    }
    val routeTitle = when {
        originCity.isNotBlank() && destCity.isNotBlank() -> "$originCity to $destCity"
        flight.originCode.isNotBlank() && flight.originCode != "---" &&
            flight.destinationCode.isNotBlank() && flight.destinationCode != "---" -> {
            "${flight.originCode} to ${flight.destinationCode}"
        }
        else -> "${flight.ident} · ${flight.status.label}"
    }

    val depTime = flight.estimatedOut.takeIf { it.isNotBlank() && it != "--:--" }
        ?: flight.scheduledOut.ifBlank { "--:--" }
    val arrTime = flight.estimatedIn.takeIf { it.isNotBlank() && it != "--:--" }
        ?: flight.scheduledIn.ifBlank { "--:--" }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF151C27),
        border = BorderStroke(1.dp, Color(0xFF232E3F))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left countdown column (~68.dp)
            Column(
                modifier = Modifier.width(68.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = countdownPair.first,
                    fontSize = if (countdownPair.first.length <= 3) 22.sp else 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = statusColor(flight.status),
                    maxLines = 1
                )
                if (countdownPair.second.isNotBlank()) {
                    Text(
                        text = countdownPair.second,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = FlightColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(54.dp)
                    .background(Color(0xFF253143))
            )
            Spacer(modifier = Modifier.width(12.dp))

            // Right info column
            Column(modifier = Modifier.weight(1f)) {
                // Top line: Airline badge + Flight number on left, status delta on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF1F2A3C), RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = airlineCode,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = FlightColors.AccentSky
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = flightNumberDisplay,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = FlightColors.TextPrimary
                        )
                    }

                    Text(
                        text = deltaPair.first,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = deltaPair.second,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Middle line: Bold city-to-city route
                Text(
                    text = routeTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = FlightColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Bottom line: Takeoff/Landing icons + times + Gate/Terminal pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlightTakeoff,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${flight.originCode.ifBlank { "---" }} $depTime",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = FlightColors.TextSecondary
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF38BDF8).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlightLand,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${flight.destinationCode.ifBlank { "---" }} $arrTime",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = FlightColors.TextSecondary
                        )
                    }

                    if (flight.gateOrigin != "TBD" && flight.gateOrigin.isNotBlank()) {
                        val term = if (flight.terminalOrigin != "-" && flight.terminalOrigin.isNotBlank()) {
                            "T${flight.terminalOrigin} · "
                        } else {
                            ""
                        }
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF1E293B), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "$term${flight.gateOrigin}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = FlightColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun countdownDisplay(flight: Flight): Pair<String, String> = when (flight.status) {
    FlightStatus.LANDED -> "LANDED" to ""
    FlightStatus.CANCELLED -> "CNCL" to ""
    FlightStatus.IN_AIR -> "${(flight.progress * 100).toInt()}%" to "IN AIR"
    FlightStatus.BOARDING -> "NOW" to "BOARDING"
    FlightStatus.DELAYED -> {
        if (flight.delayMinutes > 0) "+${flight.delayMinutes}m" to "DELAY"
        else "LATE" to "DELAYED"
    }
    FlightStatus.ON_TIME -> "ON" to "TIME"
    FlightStatus.SCHEDULED -> {
        if (flight.scheduledOut != "--:--" && flight.scheduledOut.isNotBlank()) {
            flight.scheduledOut to "SCHED"
        } else {
            "SCHED" to ""
        }
    }
}

private fun departureDeltaDisplay(flight: Flight): Pair<String, Color> = when {
    flight.status == FlightStatus.CANCELLED -> "Cancelled" to Color(0xFFEF4444)
    flight.status == FlightStatus.LANDED -> "Arrived" to Color(0xFF94A3B8)
    flight.delayMinutes > 0 -> "Departs ${flight.delayMinutes}m late" to Color(0xFFEF4444)
    flight.delayMinutes < 0 -> "Departs ${abs(flight.delayMinutes)}m early" to Color(0xFF10B981)
    flight.status == FlightStatus.DELAYED -> "Delayed" to Color(0xFFEF4444)
    flight.status == FlightStatus.BOARDING -> "Boarding" to Color(0xFF38BDF8)
    flight.status == FlightStatus.IN_AIR -> "In Air" to Color(0xFF818CF8)
    else -> "Departs On Time" to Color(0xFF10B981)
}

@Composable
private fun EmptyFlightsState(
    onAddClick: () -> Unit,
    onRefreshClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "No flights tracked yet",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = FlightColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Tap \"Search to add flights\" above or hit Refresh to sync tracked flights from GitHub.",
            fontSize = 13.sp,
            color = FlightColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAddClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FlightColors.AccentSky,
                    contentColor = Color(0xFF062030)
                ),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text("Add Flight", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onRefreshClick) {
                Text("Sync Now", color = FlightColors.AccentSky)
            }
        }
    }
}

@Composable
private fun AddFlightDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var ident by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151C27),
        titleContentColor = FlightColors.TextPrimary,
        title = {
            Text(
                text = "Add Flight",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Enter a flight number (e.g. 6E656 or AI101) and an optional departure date.",
                    fontSize = 13.sp,
                    color = FlightColors.TextSecondary
                )
                OutlinedTextField(
                    value = ident,
                    onValueChange = { ident = it.uppercase(Locale.US) },
                    label = { Text("Flight Number") },
                    placeholder = { Text("6E656") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FlightColors.AccentSky,
                        unfocusedBorderColor = FlightColors.Border,
                        focusedTextColor = FlightColors.TextPrimary,
                        unfocusedTextColor = FlightColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date (optional)") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FlightColors.AccentSky,
                        unfocusedBorderColor = FlightColors.Border,
                        focusedTextColor = FlightColors.TextPrimary,
                        unfocusedTextColor = FlightColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider(color = FlightColors.Border)
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(ident.trim(), date.trim()) },
                enabled = ident.trim().isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FlightColors.AccentSky,
                    contentColor = Color(0xFF062030)
                )
            ) {
                Text("Track Flight", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FlightColors.TextSecondary)
            }
        }
    )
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
    FlightStatus.SCHEDULED -> FlightColors.TextSecondary
    FlightStatus.ON_TIME -> FlightColors.OnTime
    FlightStatus.DELAYED -> FlightColors.Delayed
    FlightStatus.BOARDING -> FlightColors.Boarding
    FlightStatus.IN_AIR -> FlightColors.InAir
    FlightStatus.LANDED -> FlightColors.Landed
    FlightStatus.CANCELLED -> FlightColors.Danger
}
