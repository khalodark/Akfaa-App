package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** FixIt design tokens, Material 3 colour roles (design PDF, page 4). Seed: calm teal #3A6863. */
internal object AkfaaColorTokens {
    val Primary = Color(0xFF3A6863)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFBCECE5)
    val OnPrimaryContainer = Color(0xFF1F4F4A)
    val Secondary = Color(0xFF4A6360)
    val SecondaryContainer = Color(0xFFCCE8E3)
    val Tertiary = Color(0xFF47617A)
    val TertiaryContainer = Color(0xFFCEE5FF)
    val Surface = Color(0xFFF5FAF8)
    val SurfaceContainer = Color(0xFFE9EFEC)
    val SurfaceContainerHigh = Color(0xFFE3EAE7)
    val Outline = Color(0xFF6F7977)
    val OnSurface = Color(0xFF171D1C)
    val OnSurfaceVariant = Color(0xFF3F4947)
    val Error = Color(0xFFBA1A1A)
    val ErrorContainer = Color(0xFFFFDAD6)
}

/**
 * Light colour scheme from the design tokens. Roles the design does not specify keep the Material 3
 * baseline. The design has no dark theme yet.
 */
fun akfaaLightColorScheme(): ColorScheme = lightColorScheme(
    primary = AkfaaColorTokens.Primary,
    onPrimary = AkfaaColorTokens.OnPrimary,
    primaryContainer = AkfaaColorTokens.PrimaryContainer,
    onPrimaryContainer = AkfaaColorTokens.OnPrimaryContainer,
    secondary = AkfaaColorTokens.Secondary,
    secondaryContainer = AkfaaColorTokens.SecondaryContainer,
    tertiary = AkfaaColorTokens.Tertiary,
    tertiaryContainer = AkfaaColorTokens.TertiaryContainer,
    background = AkfaaColorTokens.Surface,
    onBackground = AkfaaColorTokens.OnSurface,
    surface = AkfaaColorTokens.Surface,
    surfaceContainer = AkfaaColorTokens.SurfaceContainer,
    surfaceContainerHigh = AkfaaColorTokens.SurfaceContainerHigh,
    outline = AkfaaColorTokens.Outline,
    onSurface = AkfaaColorTokens.OnSurface,
    onSurfaceVariant = AkfaaColorTokens.OnSurfaceVariant,
    error = AkfaaColorTokens.Error,
    errorContainer = AkfaaColorTokens.ErrorContainer,
)
