package com.example.dogtracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Secondary and tertiary reuse the primary accent: the design has a single accent color,
// and M3 components (e.g. the navigation bar indicator) read secondaryContainer.
private val LightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = PrimaryLight,
    inversePrimary = PrimaryDark,
    secondary = PrimaryLight,
    onSecondary = OnPrimaryLight,
    secondaryContainer = PrimaryContainerLight,
    onSecondaryContainer = PrimaryLight,
    tertiary = PrimaryLight,
    onTertiary = OnPrimaryLight,
    tertiaryContainer = PrimaryContainerLight,
    onTertiaryContainer = PrimaryLight,
    background = BackgroundLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceTint = PrimaryLight,
    inverseSurface = OnSurfaceLight,
    inverseOnSurface = OnSurfaceDark,
    error = ErrorLight,
    onError = OnPrimaryLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = ErrorLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    surfaceBright = SurfaceLight,
    surfaceDim = BackgroundLight,
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = SurfaceLight,
    surfaceContainer = SurfaceLight,
    surfaceContainerHigh = BackgroundLight,
    surfaceContainerHighest = SurfaceVariantLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = PrimaryDark,
    inversePrimary = PrimaryLight,
    secondary = PrimaryDark,
    onSecondary = OnPrimaryDark,
    secondaryContainer = PrimaryContainerDark,
    onSecondaryContainer = PrimaryDark,
    tertiary = PrimaryDark,
    onTertiary = OnPrimaryDark,
    tertiaryContainer = PrimaryContainerDark,
    onTertiaryContainer = PrimaryDark,
    background = BackgroundDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceTint = PrimaryDark,
    inverseSurface = OnSurfaceDark,
    inverseOnSurface = OnSurfaceLight,
    error = ErrorDark,
    onError = OnPrimaryDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = ErrorDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    surfaceBright = SurfaceVariantDark,
    surfaceDim = BackgroundDark,
    surfaceContainerLowest = BackgroundDark,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = SurfaceDark,
    surfaceContainerHighest = SurfaceVariantDark,
)

/** Colors the design uses that have no slot in the M3 [ColorScheme]. */
@Immutable
data class ExtendedColors(
    val positive: Color,
    val positiveContainer: Color,
    /** Positive color on inverse surfaces (e.g. the dark undo snackbar in light theme). */
    val inversePositive: Color,
    val categoryMeds: Color,
    val categoryCare: Color,
    val categoryVet: Color,
    val categoryWeight: Color,
    /** Background of a segmented toggle (the calendar's week/month switch). */
    val segmentedTrack: Color,
)

private val LightExtendedColors = ExtendedColors(
    positive = PositiveLight,
    positiveContainer = PositiveContainerLight,
    inversePositive = PositiveDark,
    categoryMeds = CategoryMedsLight,
    categoryCare = CategoryCareLight,
    categoryVet = CategoryVetLight,
    categoryWeight = CategoryWeightLight,
    segmentedTrack = SegmentedTrackLight,
)

private val DarkExtendedColors = ExtendedColors(
    positive = PositiveDark,
    positiveContainer = PositiveContainerDark,
    inversePositive = PositiveLight,
    categoryMeds = CategoryMedsDark,
    categoryCare = CategoryCareDark,
    categoryVet = CategoryVetDark,
    categoryWeight = CategoryWeightDark,
    segmentedTrack = SurfaceVariantDark,
)

private val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

// Dynamic color is off on purpose: the fixed palette is part of the design.
@Composable
fun DogTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalExtendedColors provides if (darkTheme) DarkExtendedColors else LightExtendedColors
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            shapes = Shapes,
            content = content
        )
    }
}

object DogTrackerTheme {
    val extendedColors: ExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalExtendedColors.current
}
