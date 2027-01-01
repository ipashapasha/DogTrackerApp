package com.example.dogtracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Largest text scale inside fixed-height bars (the voice bar, the navigation); content elsewhere scales fully. */
const val BAR_MAX_FONT_SCALE = 1.5f

/** Caps the system font scale for [content] so a fixed-height bar keeps its labels readable instead of clipped. */
@Composable
fun CappedFontScale(max: Float = BAR_MAX_FONT_SCALE, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
    }
}
