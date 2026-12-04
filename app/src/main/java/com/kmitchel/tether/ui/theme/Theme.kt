package com.kmitchel.tether.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TetherColors {
    val Background = Color(0xFF0D1117)
    val Surface = Color(0xFF161B22)
    val SurfaceElevated = Color(0xFF1C2128)
    val Border = Color(0xFF30363D)
    val TextPrimary = Color(0xFFE6EDF3)
    val TextSecondary = Color(0xFF8B949E)
    val Accent = Color(0xFF58A6FF)
    val Connected = Color(0xFF3FB950)
    val Connecting = Color(0xFFD29922)
    val Error = Color(0xFFF85149)
}

private val TetherDarkScheme = darkColorScheme(
    primary = TetherColors.Accent,
    onPrimary = Color(0xFF0D1117),
    secondary = TetherColors.Connected,
    onSecondary = Color(0xFF0D1117),
    background = TetherColors.Background,
    onBackground = TetherColors.TextPrimary,
    surface = TetherColors.Surface,
    onSurface = TetherColors.TextPrimary,
    surfaceVariant = TetherColors.SurfaceElevated,
    onSurfaceVariant = TetherColors.TextSecondary,
    outline = TetherColors.Border,
    error = TetherColors.Error,
    onError = Color(0xFF0D1117),
)

private val TetherTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = TetherColors.TextSecondary),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace),
)

@Composable
fun TetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TetherDarkScheme,
        typography = TetherTypography,
        content = content,
    )
}
