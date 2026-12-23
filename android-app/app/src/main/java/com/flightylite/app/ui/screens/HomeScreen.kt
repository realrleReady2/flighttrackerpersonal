package com.flightylite.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.flightylite.app.data.AirportDirectory
import com.flightylite.app.data.AirportInfo
import com.flightylite.app.data.Flight
import com.flightylite.app.data.FlightStatus
import com.flightylite.app.ui.theme.FlightColors
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class FlightFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PAST("Past")
}

private val SheetWhite = Color(0xFFFFFFFF)
private val SheetFill = Color(0xFFF2F2F7)
private val InkBlack = Color(0xFF000000)
private val InkSecondary = Color(0xFF8E8E93)
private val Hairline = Color(0xFFE5E5EA)
private val FlightyGreen = Color(0xFF34C759)
private val FlightyRed = Color(0xFFFF3B30)
private val FlightyBlue = Color(0xFF0A84FF)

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
        containerColor = SheetWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(SheetWhite)
        ) {
            InteractiveMapHeader(
                flights = flights,
                activeFlights = activeFlights,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.47f)
                    .align(Alignment.TopCenter)
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.58f)
                    .align(Alignment.BottomCenter),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = SheetWhite,
                shadowElevation = 18.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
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
                                .background(Hairline)
                        )
                    }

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
                                    text = "My Flights",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.6).sp,
                                    color = InkBlack
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Filter flights",
                                    tint = InkBlack,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false },
                                modifier = Modifier.background(SheetWhite)
                            ) {
                                FlightFilter.values().forEach { filter ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = filter.label,
                                                color = if (filter == selectedFilter) {
                                                    FlightyBlue
                                                } else {
                                                    InkBlack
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
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(SheetFill)
                                    .clickable(enabled = !isRefreshing, onClick = onRefreshClick),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = InkSecondary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh flights",
                                        tint = InkBlack,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(SheetFill)
                                    .clickable(onClick = onOpenProfile),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "Flighty Passport",
                                    tint = InkBlack,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                            .clickable { showAddDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        color = SheetFill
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
                                tint = InkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Search to add flights",
                                fontSize = 15.sp,
                                color = InkSecondary
                            )
                        }
                    }

                    if (visibleActive.isEmpty() && visiblePast.isEmpty()) {
                        EmptyFlightsState(
                            onAddClick = { showAddDialog = true },
                            onRefreshClick = onRefreshClick
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 2.dp,
                                bottom = 28.dp
                            )
                        ) {
                            if (selectedFilter == FlightFilter.ALL || selectedFilter == FlightFilter.ACTIVE) {
                                item(key = "header_active") {
                                    SectionHeader(title = "Active Flights")
                                }
                                if (visibleActive.isEmpty()) {
                                    item(key = "empty_active") {
                                        Text(
                                            text = "No active flights right now.",
                                            color = InkSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(vertical = 8.dp)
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
                                    Spacer(modifier = Modifier.height(10.dp))
                                    SectionHeader(title = "Past Flights")
                                }
                                if (visiblePast.isEmpty()) {
                                    item(key = "empty_past") {
                                        Text(
                                            text = "No past flights yet.",
                                            color = InkSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(vertical = 8.dp)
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
private fun InteractiveMapHeader(
    flights: List<Flight>,
    activeFlights: List<Flight>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var useAlternateTiles by remember { mutableStateOf(false) }

    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            val basePath = File(context.cacheDir, "osmdroid")
            osmdroidBasePath = basePath
            osmdroidTileCache = File(basePath, "tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setMinZoomLevel(2.0)
            setMaxZoomLevel(19.0)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(5.0)
            controller.setCenter(GeoPoint(INDIA_LAT, INDIA_LON))
            setBackgroundColor(android.graphics.Color.rgb(214, 232, 244))
        }
    }

    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    LaunchedEffect(flights, activeFlights) {
        val targetFlight = activeFlights.firstOrNull {
            AirportDirectory.lookup(it.originCode) != null &&
                AirportDirectory.lookup(it.destinationCode) != null
        } ?: flights.firstOrNull {
            AirportDirectory.lookup(it.originCode) != null &&
                AirportDirectory.lookup(it.destinationCode) != null
        }
        val origin = targetFlight?.let { AirportDirectory.lookup(it.originCode) }
        val dest = targetFlight?.let { AirportDirectory.lookup(it.destinationCode) }
        if (origin != null && dest != null) {
            val midLat = (origin.lat + dest.lat) / 2.0
            val midLon = (origin.lon + dest.lon) / 2.0
            val span = maxOf(abs(origin.lat - dest.lat), abs(origin.lon - dest.lon))
            val zoom = when {
                span < 4.0 -> 6.5
                span < 10.0 -> 5.5
                span < 20.0 -> 4.6
                span < 45.0 -> 3.6
                else -> 2.8
            }
            mapView.controller.setZoom(zoom)
            mapView.controller.setCenter(GeoPoint(midLat, midLon))
            mapView.invalidate()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            update = { map ->
                updateMapOverlays(mapView = map, flights = flights)
            },
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapControlPill(
                icon = Icons.Rounded.Public,
                contentDescription = "Reset map zoom",
                isActive = false,
                onClick = {
                    mapView.controller.setZoom(5.0)
                    mapView.controller.setCenter(GeoPoint(INDIA_LAT, INDIA_LON))
                    mapView.invalidate()
                }
            )
            MapControlPill(
                icon = Icons.Rounded.Layers,
                contentDescription = "Toggle tile style",
                isActive = useAlternateTiles,
                onClick = {
                    useAlternateTiles = !useAlternateTiles
                    mapView.setTileSource(
                        if (useAlternateTiles) TileSourceFactory.OpenTopo else TileSourceFactory.MAPNIK
                    )
                    mapView.invalidate()
                }
            )
            MapControlPill(
                icon = Icons.Rounded.MyLocation,
                contentDescription = "Center on tracked flight",
                isActive = false,
                onClick = {
                    val targetFlight = activeFlights.firstOrNull {
                        AirportDirectory.lookup(it.originCode) != null &&
                            AirportDirectory.lookup(it.destinationCode) != null
                    } ?: activeFlights.firstOrNull() ?: flights.firstOrNull()
                    val origin = targetFlight?.let { AirportDirectory.lookup(it.originCode) }
                    val dest = targetFlight?.let { AirportDirectory.lookup(it.destinationCode) }
                    when {
                        origin != null && dest != null -> {
                            mapView.controller.setZoom(4.5)
                            mapView.controller.setCenter(
                                GeoPoint(
                                    (origin.lat + dest.lat) / 2.0,
                                    (origin.lon + dest.lon) / 2.0
                                )
                            )
                            mapView.invalidate()
                        }
                        origin != null -> {
                            mapView.controller.setZoom(7.0)
                            mapView.controller.setCenter(GeoPoint(origin.lat, origin.lon))
                            mapView.invalidate()
                        }
                        else -> {
                            mapView.controller.setZoom(5.0)
                            mapView.controller.setCenter(GeoPoint(INDIA_LAT, INDIA_LON))
                            mapView.invalidate()
                        }
                    }
                }
            )
        }
    }
}

private fun updateMapOverlays(mapView: MapView, flights: List<Flight>) {
    mapView.overlays.clear()

    val airports = linkedMapOf<String, AirportInfo>()

    flights.forEach { flight ->
        val origin = AirportDirectory.lookup(flight.originCode) ?: return@forEach
        val dest = AirportDirectory.lookup(flight.destinationCode) ?: return@forEach
        airports[origin.iata] = origin
        airports[dest.iata] = dest

        val arcPoints = buildArcPoints(origin.lat, origin.lon, dest.lat, dest.lon)
        val routeColor = when {
            flight.isPast -> Color(0xFF6366F1)
            flight.status == FlightStatus.IN_AIR -> Color(0xFF34C759)
            else -> Color(0xFF0A84FF)
        }

        val haloPolyline = Polyline(mapView).apply {
            setPoints(arcPoints)
            outlinePaint.color = Color.White.copy(alpha = 0.8f).toArgb()
            outlinePaint.strokeWidth = 12f
            outlinePaint.style = Paint.Style.STROKE
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        mapView.overlays.add(haloPolyline)

        val corePolyline = Polyline(mapView).apply {
            setPoints(arcPoints)
            outlinePaint.color = routeColor.toArgb()
            outlinePaint.strokeWidth = 6f
            outlinePaint.style = Paint.Style.STROKE
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        mapView.overlays.add(corePolyline)
    }

    val dotIcon = createAirportDotDrawable(mapView.context)
    airports.values.forEach { airport ->
        val marker = Marker(mapView).apply {
            position = GeoPoint(airport.lat, airport.lon)
            icon = dotIcon
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "${airport.iata} · ${airport.city}"
            snippet = airport.country
        }
        mapView.overlays.add(marker)
    }

    mapView.invalidate()
}

private fun createAirportDotDrawable(context: Context): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (14f * density).roundToInt().coerceAtLeast(14)
    val paddingPx = (4f * density).roundToInt().coerceAtLeast(4)
    val totalPx = sizePx + paddingPx * 2

    val bitmap = Bitmap.createBitmap(totalPx, totalPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = totalPx / 2f
    val cy = totalPx / 2f
    val outerRadius = sizePx / 2f
    val innerRadius = outerRadius * 0.56f

    // Subtle shadow ring
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(55, 0, 0, 0)
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy + 1f * density, outerRadius + 0.5f * density, shadowPaint)

    // Crisp white outer ring
    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, outerRadius, ringPaint)

    // Flighty blue core
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#0A84FF")
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, innerRadius, corePaint)

    return BitmapDrawable(context.resources, bitmap)
}

private fun buildArcPoints(
    originLat: Double,
    originLon: Double,
    destLat: Double,
    destLon: Double
): List<GeoPoint> {
    val steps = 32
    val dx = destLon - originLon
    val dy = destLat - originLat
    val dist = hypot(dx, dy)
    val bulge = dist * 0.18
    val perpLat = if (dist == 0.0) 0.0 else -dx / dist
    val perpLon = if (dist == 0.0) 0.0 else dy / dist
    val ctrlLat = (originLat + destLat) / 2.0 + perpLat * bulge
    val ctrlLon = (originLon + destLon) / 2.0 + perpLon * bulge

    return (0..steps).map { i ->
        val t = i.toDouble() / steps.toDouble()
        val oneMinusT = 1.0 - t
        val lat = oneMinusT * oneMinusT * originLat + 2.0 * oneMinusT * t * ctrlLat + t * t * destLat
        val lon = oneMinusT * oneMinusT * originLon + 2.0 * oneMinusT * t * ctrlLon + t * t * destLon
        GeoPoint(lat, lon)
    }
}

private const val INDIA_LAT = 21.0
private const val INDIA_LON = 78.9

@Composable
private fun MapControlPill(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (isActive) {
                    Color.White.copy(alpha = 0.98f)
                } else {
                    Color.White.copy(alpha = 0.86f)
                }
            )
            .border(
                width = 0.5.dp,
                color = if (isActive) {
                    FlightyBlue.copy(alpha = 0.55f)
                } else {
                    Color.White.copy(alpha = 0.75f)
                },
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isActive) FlightyBlue else Color(0xFF1C1C1E),
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(Locale.US),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.0.sp,
        color = InkSecondary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(SheetWhite)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(72.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = countdownPair.first,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    fontSize = when {
                        countdownPair.first.length <= 3 -> 26.sp
                        countdownPair.first.length <= 5 -> 16.sp
                        else -> 13.sp
                    },
                    fontWeight = FontWeight.ExtraBold,
                    color = InkBlack,
                    maxLines = 1
                )
                if (countdownPair.second.isNotBlank()) {
                    Text(
                        text = countdownPair.second.uppercase(Locale.US),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = InkSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFFEAF2FF), RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = airlineCode,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = FlightyBlue
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = flightNumberDisplay,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkSecondary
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

                Text(
                    text = routeTitle,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkBlack,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(7.dp))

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
                                .background(FlightyGreen.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlightTakeoff,
                                contentDescription = null,
                                tint = FlightyGreen,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${flight.originCode.ifBlank { "---" }} $depTime",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF3A3A3C)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(FlightyRed.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlightLand,
                                contentDescription = null,
                                tint = FlightyRed,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${flight.destinationCode.ifBlank { "---" }} $arrTime",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF3A3A3C)
                        )
                    }

                    val hasTerm = flight.terminalOrigin != "-" && flight.terminalOrigin.isNotBlank()
                    val hasGate = flight.gateOrigin != "TBD" && flight.gateOrigin.isNotBlank()
                    if (hasTerm || hasGate) {
                        val termText = if (hasTerm) "T${flight.terminalOrigin.removePrefix("T")}" else ""
                        val pillText = listOf(termText, if (hasGate) flight.gateOrigin else "")
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        Box(
                            modifier = Modifier
                                .background(SheetFill, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = pillText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1C1C1E)
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Hairline, thickness = 0.5.dp)
    }
}

private fun countdownDisplay(flight: Flight): Pair<String, String> = when (flight.status) {
    FlightStatus.LANDED -> "LANDED" to ""
    FlightStatus.CANCELLED -> "CNCL" to ""
    FlightStatus.IN_AIR -> "IN AIR" to ""
    FlightStatus.BOARDING -> "NOW" to "BOARDING"
    else -> {
        val rawTime = flight.estimatedOut.takeIf { it.isNotBlank() && it != "--:--" }
            ?: flight.scheduledOut
        val minutes = minutesUntilDeparture(flight.date, rawTime)
        when {
            rawTime.isBlank() || rawTime == "--:--" || minutes == null -> "SCHED" to ""
            minutes <= 0 -> "SCHED" to ""
            minutes < 60 -> minutes.toString() to "MINUTES"
            else -> {
                val hours = minutes / 60
                val mins = minutes % 60
                if (mins == 0) {
                    "${hours}h" to "HOURS"
                } else {
                    "${hours}h" to "$mins MINUTES"
                }
            }
        }
    }
}

private fun minutesUntilDeparture(date: String, rawTime: String): Int? {
    if (rawTime.isBlank() || rawTime == "--:--") return null
    val timeFormat = SimpleDateFormat("HH:mm", Locale.US)
    val parsedTime = runCatching { timeFormat.parse(rawTime.trim()) }.getOrNull() ?: return null
    val now = Date()
    val target = Calendar.getInstance().apply {
        time = now
        if (date.isNotBlank()) {
            runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date.trim()) }
                .getOrNull()
                ?.let { parsedDate ->
                    val dateCal = Calendar.getInstance().apply { time = parsedDate }
                    set(Calendar.YEAR, dateCal.get(Calendar.YEAR))
                    set(Calendar.MONTH, dateCal.get(Calendar.MONTH))
                    set(Calendar.DAY_OF_MONTH, dateCal.get(Calendar.DAY_OF_MONTH))
                }
        }
        val timeCal = Calendar.getInstance().apply { time = parsedTime }
        set(Calendar.HOUR_OF_DAY, timeCal.get(Calendar.HOUR_OF_DAY))
        set(Calendar.MINUTE, timeCal.get(Calendar.MINUTE))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diffMillis = target.timeInMillis - now.time
    return (diffMillis / 60000.0).roundToInt()
}

private fun departureDeltaDisplay(flight: Flight): Pair<String, Color> = when {
    flight.status == FlightStatus.CANCELLED -> "Cancelled" to FlightyRed
    flight.status == FlightStatus.LANDED && flight.delayMinutes < 0 -> "Arrived Early" to FlightyGreen
    flight.status == FlightStatus.LANDED -> "Arrived" to InkSecondary
    flight.delayMinutes > 0 -> "Departs ${flight.delayMinutes}m late" to FlightyRed
    flight.delayMinutes < 0 -> "Departs ${abs(flight.delayMinutes)}m early" to FlightyGreen
    flight.status == FlightStatus.DELAYED -> "Delayed" to FlightyRed
    flight.status == FlightStatus.BOARDING -> "Boarding" to FlightyGreen
    flight.status == FlightStatus.IN_AIR -> "In Air" to FlightyGreen
    else -> "Departs On Time" to FlightyGreen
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
            color = InkBlack
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Tap \"Search to add flights\" above or hit Refresh to sync tracked flights from GitHub.",
            fontSize = 13.sp,
            color = InkSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAddClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = InkBlack,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text("Add Flight", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onRefreshClick) {
                Text("Sync Now", color = FlightyBlue)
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
        containerColor = SheetWhite,
        titleContentColor = InkBlack,
        textContentColor = InkBlack,
        title = {
            Text(
                text = "Add Flight",
                fontWeight = FontWeight.Bold,
                color = InkBlack
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Enter a flight number (e.g. 6E656 or AI101) and an optional departure date.",
                    fontSize = 13.sp,
                    color = InkSecondary
                )
                OutlinedTextField(
                    value = ident,
                    onValueChange = { ident = it.uppercase(Locale.US) },
                    label = { Text("Flight Number") },
                    placeholder = { Text("6E656") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SheetFill,
                        unfocusedContainerColor = SheetFill,
                        focusedBorderColor = FlightyBlue,
                        unfocusedBorderColor = Hairline,
                        focusedTextColor = InkBlack,
                        unfocusedTextColor = InkBlack,
                        focusedLabelColor = FlightyBlue,
                        unfocusedLabelColor = InkSecondary,
                        focusedPlaceholderColor = InkSecondary,
                        unfocusedPlaceholderColor = InkSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date (optional)") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SheetFill,
                        unfocusedContainerColor = SheetFill,
                        focusedBorderColor = FlightyBlue,
                        unfocusedBorderColor = Hairline,
                        focusedTextColor = InkBlack,
                        unfocusedTextColor = InkBlack,
                        focusedLabelColor = FlightyBlue,
                        unfocusedLabelColor = InkSecondary,
                        focusedPlaceholderColor = InkSecondary,
                        unfocusedPlaceholderColor = InkSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(ident.trim(), date.trim()) },
                enabled = ident.trim().isNotBlank(),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FlightyBlue,
                    contentColor = Color.White
                )
            ) {
                Text("Track Flight", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSecondary)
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
