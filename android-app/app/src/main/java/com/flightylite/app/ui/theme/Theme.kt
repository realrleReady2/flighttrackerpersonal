package com.flightylite.app.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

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

private val FlightyLightColorScheme = lightColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF34C759),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFFE5E5EA)
)

private val FlightyTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        color = Color(0xFF000000)
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color(0xFF000000)
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color(0xFF000000)
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = Color(0xFF8E8E93)
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = Color(0xFF000000)
    )
)

@Composable
fun FlightyLiteTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = true
            }
        }
    }

    MaterialTheme(
        colorScheme = FlightyLightColorScheme,
        typography = FlightyTypography,
        content = content
    )
}
