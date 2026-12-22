package com.flightylite.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object FlightColors {
    val Background = Color(0xFF0B0F14)
    val Surface = Color(0xFF141A23)
    val SurfaceElevated = Color(0xFF1C2430)
    val Border = Color(0xFF283242)
    val TextPrimary = Color(0xFFF3F6FA)
    val TextSecondary = Color(0xFF94A3B8)
    val AccentSky = Color(0xFF38BDF8)
    val OnTime = Color(0xFF22C55E)
    val Delayed = Color(0xFFF59E0B)
    val Boarding = Color(0xFF38BDF8)
    val InAir = Color(0xFF818CF8)
    val Landed = Color(0xFF94A3B8)
    val Danger = Color(0xFFEF4444)
}

private val FlightyDarkColorScheme = darkColorScheme(
    primary = FlightColors.AccentSky,
    onPrimary = Color(0xFF062030),
    secondary = FlightColors.OnTime,
    onSecondary = Color(0xFF052411),
    background = FlightColors.Background,
    onBackground = FlightColors.TextPrimary,
    surface = FlightColors.Surface,
    onSurface = FlightColors.TextPrimary,
    surfaceVariant = FlightColors.SurfaceElevated,
    onSurfaceVariant = FlightColors.TextSecondary,
    outline = FlightColors.Border
)

private val FlightyTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        color = FlightColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = FlightColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = FlightColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = FlightColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = FlightColors.TextPrimary
    )
)

@Composable
fun FlightyLiteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FlightyDarkColorScheme,
        typography = FlightyTypography,
        content = content
    )
}
