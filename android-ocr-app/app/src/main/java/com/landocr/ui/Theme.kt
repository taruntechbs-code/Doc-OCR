package com.landocr.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Apple-minimal OLED dark palette
val CanvasBlack = Color(0xFF000000)
val NavBarDark = Color(0xFF0B0B0D)
val SurfaceGrouped = Color(0xFF1C1C1E)
val SurfaceElevated = Color(0xFF2C2C2E)
val HairlineDivider = Color(0xFF2C2C2E)
val LabelPrimary = Color(0xFFFFFFFF)
val LabelSecondary = Color(0xFF98989F)
val LabelTertiary = Color(0xFF636366)

val AccentBlue = Color(0xFF0A84FF)
val AccentGreen = Color(0xFF30D158)
val AccentAmber = Color(0xFFFF9F0A)
val AccentRed = Color(0xFFFF453A)

private val LandOcrDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D2D4D),
    onPrimaryContainer = Color(0xFFD6EAFF),
    secondary = AccentGreen,
    onSecondary = Color(0xFF03210D),
    secondaryContainer = Color(0xFF0E2F18),
    onSecondaryContainer = Color(0xFFC8F7D4),
    tertiary = AccentAmber,
    onTertiary = Color(0xFF2A1800),
    background = CanvasBlack,
    onBackground = LabelPrimary,
    surface = SurfaceGrouped,
    onSurface = LabelPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = LabelSecondary,
    outline = HairlineDivider,
    error = AccentRed,
    onError = Color.White
)

private val LandOcrTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        lineHeight = 36.sp
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp
    )
)

@Composable
fun LandOcrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LandOcrDarkColorScheme,
        typography = LandOcrTypography,
        content = content
    )
}
