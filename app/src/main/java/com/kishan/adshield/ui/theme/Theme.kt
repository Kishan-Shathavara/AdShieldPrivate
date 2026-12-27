package com.kishan.adshield.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Shared color tokens for AdShield Private's industrial cyber-security dark palette. */
object AdShieldColors {
    val Cyan = Color(0xFF00E5FF)
    val OnCyan = Color(0xFF030712)
    val CyanContainer = Color(0xFF082638)
    val OnCyanContainer = Color(0xFF80F0FF)

    val Violet = Color(0xFF8B5CF6)
    val VioletContainer = Color(0xFF241548)
    val OnVioletContainer = Color(0xFFDDD6FE)

    val Emerald = Color(0xFF00E676)
    val OnEmerald = Color(0xFF01240F)
    val EmeraldContainer = Color(0xFF003817)
    val OnEmeraldContainer = Color(0xFFA7F3D0)

    val Background = Color(0xFF050811)
    val Surface = Color(0xFF0A0F1D)
    val SurfaceVariant = Color(0xFF101828)
    val SurfaceContainerLowest = Color(0xFF03050A)
    val SurfaceContainerLow = Color(0xFF070B14)
    val SurfaceContainer = Color(0xFF0D1424)
    val SurfaceContainerHigh = Color(0xFF131E34)
    val SurfaceContainerHighest = Color(0xFF1A2744)

    val Outline = Color(0xFF1C283E)
    val OutlineVariant = Color(0xFF283854)
    val Divider = Color(0xFF19253B)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)

    val Error = Color(0xFFFF3B30)
    val ErrorContainer = Color(0xFF450D0A)
    val OnErrorContainer = Color(0xFFFFB4AB)
}

val IndustrialDarkColorScheme = darkColorScheme(
    primary = AdShieldColors.Cyan,
    onPrimary = AdShieldColors.OnCyan,
    primaryContainer = AdShieldColors.CyanContainer,
    onPrimaryContainer = AdShieldColors.OnCyanContainer,
    secondary = AdShieldColors.Violet,
    onSecondary = Color.White,
    secondaryContainer = AdShieldColors.VioletContainer,
    onSecondaryContainer = AdShieldColors.OnVioletContainer,
    tertiary = AdShieldColors.Emerald,
    onTertiary = AdShieldColors.OnEmerald,
    tertiaryContainer = AdShieldColors.EmeraldContainer,
    onTertiaryContainer = AdShieldColors.OnEmeraldContainer,
    background = AdShieldColors.Background,
    onBackground = AdShieldColors.TextPrimary,
    surface = AdShieldColors.Surface,
    onSurface = AdShieldColors.TextPrimary,
    surfaceVariant = AdShieldColors.SurfaceVariant,
    onSurfaceVariant = AdShieldColors.TextMuted,
    surfaceContainerLowest = AdShieldColors.SurfaceContainerLowest,
    surfaceContainerLow = AdShieldColors.SurfaceContainerLow,
    surfaceContainer = AdShieldColors.SurfaceContainer,
    surfaceContainerHigh = AdShieldColors.SurfaceContainerHigh,
    surfaceContainerHighest = AdShieldColors.SurfaceContainerHighest,
    outline = AdShieldColors.Outline,
    outlineVariant = AdShieldColors.OutlineVariant,
    error = AdShieldColors.Error,
    onError = Color.White,
    errorContainer = AdShieldColors.ErrorContainer,
    onErrorContainer = AdShieldColors.OnErrorContainer
)

@Composable
fun AdShieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IndustrialDarkColorScheme,
        content = content
    )
}
