package com.landocr.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val StatusEligibleGreen = Color(0xFF4ADE80)
val StatusEligibleBg = Color(0xFF0D2818)
val StatusHoldAmber = Color(0xFFFBBF24)
val StatusHoldBg = Color(0xFF2B1F09)
val StatusRejectRed = Color(0xFFF87171)
val StatusRejectBg = Color(0xFF2E1215)
val AccentCyan = Color(0xFF38BDF8)
val AccentCyanBg = Color(0xFF0C2638)
val SurfaceElevated = Color(0xFF161E2B)
val SurfaceBorder = Color(0xFF243044)
val MutedSlate = Color(0xFF94A3B8)

private val LandOcrDarkColorScheme = darkColorScheme(
    primary = StatusEligibleGreen,
    onPrimary = Color(0xFF052E16),
    primaryContainer = Color(0xFF14532D),
    onPrimaryContainer = Color(0xFFBBF7D0),
    secondary = AccentCyan,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = StatusHoldAmber,
    onTertiary = Color(0xFF451A03),
    background = Color(0xFF090D12),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = MutedSlate,
    outline = SurfaceBorder,
    error = StatusRejectRed,
    onError = Color(0xFF450A0A)
)

private val LandOcrTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp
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
