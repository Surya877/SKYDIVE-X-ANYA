package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SkydiveDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = InkPrimary,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueGlow,
    secondary = AnyaRose,
    onSecondary = VoidCanvas,
    secondaryContainer = AnyaRoseContainer,
    onSecondaryContainer = AnyaRoseSoft,
    tertiary = EmeraldSpark,
    onTertiary = VoidCanvas,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldSpark,
    background = VoidCanvas,
    onBackground = InkPrimary,
    surface = SurfaceObsidian,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = VoidCanvas,
    surfaceContainerLow = SurfaceObsidian,
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceBright,
    surfaceContainerHighest = ColorTokens.HighestSurface,
    outline = HairlineStrong,
    outlineVariant = HairlineSlate,
    error = CrimsonStop,
    onError = InkPrimary,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonStop,
)

private object ColorTokens {
    val HighestSurface = androidx.compose.ui.graphics.Color(0xFF212E4F)
}

val SkydiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun SkydiveAnyaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkydiveDarkColorScheme,
        typography = SkydiveTypography,
        shapes = SkydiveShapes,
        content = content,
    )
}
