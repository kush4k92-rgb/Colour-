package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VesperDarkColorScheme = darkColorScheme(
    primary = VesperCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = VesperCyanDim,
    onPrimaryContainer = VesperCyanGlow,
    secondary = VesperTeal,
    onSecondary = ObsidianVoid,
    secondaryContainer = GlassSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = TagQuality,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = DeepSlate,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = DeepSlate,
    surfaceContainer = GlassSurface,
    surfaceContainerHigh = GlassSurfaceElevated,
    surfaceContainerHighest = GlassSurfaceHigh,
    outline = GlassStroke,
    outlineVariant = GlassStrokeBright,
    error = StatusError,
    onError = ObsidianVoid,
    errorContainer = StatusErrorBg,
    onErrorContainer = StatusError,
)

val VesperShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun VesperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VesperDarkColorScheme,
        typography = VesperTypography,
        shapes = VesperShapes,
        content = content,
    )
}
