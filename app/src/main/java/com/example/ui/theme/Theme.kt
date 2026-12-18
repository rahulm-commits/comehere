package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val KnectDarkColorScheme = darkColorScheme(
    primary = KnectViolet,
    onPrimary = KnectOnViolet,
    primaryContainer = KnectVioletContainer,
    onPrimaryContainer = KnectOnBackground,
    secondary = KnectGold,
    onSecondary = KnectBackground,
    secondaryContainer = KnectGoldContainer,
    onSecondaryContainer = KnectGold,
    tertiary = KnectEmerald,
    onTertiary = KnectBackground,
    tertiaryContainer = KnectEmeraldContainer,
    onTertiaryContainer = KnectEmerald,
    error = KnectRose,
    onError = KnectOnViolet,
    errorContainer = KnectRoseContainer,
    onErrorContainer = KnectRose,
    background = KnectBackground,
    onBackground = KnectOnBackground,
    surface = KnectSurface,
    onSurface = KnectOnSurface,
    surfaceVariant = KnectSurfaceContainerHigh,
    onSurfaceVariant = KnectOnSurfaceVariant,
    surfaceContainerLowest = KnectBackground,
    surfaceContainerLow = KnectSurface,
    surfaceContainer = KnectSurfaceContainer,
    surfaceContainerHigh = KnectSurfaceContainerHigh,
    surfaceContainerHighest = KnectSurfaceContainerHighest,
    outline = KnectOutline,
    outlineVariant = KnectOutlineSubtle
)

val KnectShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KnectTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = KnectDarkColorScheme,
        typography = KnectTypography,
        shapes = KnectShapes,
        content = content
    )
}
