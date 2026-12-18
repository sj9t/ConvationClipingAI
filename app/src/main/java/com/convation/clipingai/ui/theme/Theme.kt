package com.convation.clipingai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StudioColors {
    val Background = Color(0xFF0B0E14)
    val Surface = Color(0xFF121722)
    val SurfaceElevated = Color(0xFF182030)
    val SurfaceBorder = Color(0xFF253047)
    val Primary = Color(0xFF3B82F6)
    val PrimaryContainer = Color(0xFF1E3A5F)
    val AccentCyan = Color(0xFF22D3EE)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFEF4444)
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioColors.Primary,
    onPrimary = Color.White,
    primaryContainer = StudioColors.PrimaryContainer,
    onPrimaryContainer = Color(0xFFDCEAFE),
    secondary = StudioColors.AccentCyan,
    onSecondary = Color(0xFF04222A),
    secondaryContainer = Color(0xFF163742),
    onSecondaryContainer = Color(0xFFCFFAFE),
    background = StudioColors.Background,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.Surface,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.SurfaceElevated,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.SurfaceBorder,
    error = StudioColors.Error,
    onError = Color.White,
    inverseSurface = StudioColors.SurfaceElevated,
    inverseOnSurface = StudioColors.TextPrimary,
    inversePrimary = StudioColors.AccentCyan
)

private val StudioTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = StudioColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = StudioColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = StudioColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = StudioColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = StudioColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = StudioColors.TextSecondary
    )
)

@Composable
fun ConvationTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = StudioTypography,
        content = content
    )
}
