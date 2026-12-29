package com.kazevel.air.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object KazevelColors {
    val BgDeep = Color(0xFF070B14)
    val BgElevated = Color(0xFF0B1220)
    val CardSurface = Color(0xE00F172A)
    val CardSurfaceSolid = Color(0xFF0F172A)
    val CardHighlight = Color(0xFF162136)
    val BorderSubtle = Color(0xFF1E293B)
    val BorderStrong = Color(0xFF334155)

    val Cyan = Color(0xFF22D3EE)
    val CyanDim = Color(0x2822D3EE)
    val Pink = Color(0xFFEC4899)
    val PinkDim = Color(0x28EC4899)
    val Emerald = Color(0xFF10B981)
    val EmeraldDim = Color(0x2810B981)
    val Amber = Color(0xFFF59E0B)
    val AmberDim = Color(0x28F59E0B)
    val Red = Color(0xFFEF4444)
    val RedDim = Color(0x28EF4444)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val KazevelDarkColorScheme = darkColorScheme(
    primary = KazevelColors.Cyan,
    onPrimary = Color(0xFF03151B),
    primaryContainer = KazevelColors.CyanDim,
    onPrimaryContainer = KazevelColors.Cyan,
    secondary = KazevelColors.Pink,
    onSecondary = Color(0xFF2A0416),
    secondaryContainer = KazevelColors.PinkDim,
    onSecondaryContainer = KazevelColors.Pink,
    tertiary = KazevelColors.Emerald,
    onTertiary = Color(0xFF021A12),
    background = KazevelColors.BgDeep,
    onBackground = KazevelColors.TextPrimary,
    surface = KazevelColors.CardSurfaceSolid,
    onSurface = KazevelColors.TextPrimary,
    surfaceVariant = KazevelColors.CardHighlight,
    onSurfaceVariant = KazevelColors.TextSecondary,
    outline = KazevelColors.BorderSubtle,
    outlineVariant = KazevelColors.BorderStrong,
    error = KazevelColors.Red,
    onError = Color.White
)

private val KazevelTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp,
        color = KazevelColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        color = KazevelColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 1.1.sp,
        color = KazevelColors.TextSecondary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = KazevelColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        color = KazevelColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = KazevelColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp,
        color = KazevelColors.TextSecondary
    )
)

@Composable
fun KazevelAirTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KazevelDarkColorScheme,
        typography = KazevelTypography,
        content = content
    )
}
