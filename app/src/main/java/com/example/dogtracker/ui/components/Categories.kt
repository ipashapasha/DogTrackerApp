package com.example.dogtracker.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.ui.theme.DogTrackerTheme

@StringRes
fun categoryName(category: CareCategory): Int = when (category) {
    CareCategory.MEDS -> R.string.category_meds
    CareCategory.CARE -> R.string.category_care
    CareCategory.VET -> R.string.category_vet
    CareCategory.WEIGHT -> R.string.category_weight
}

/** The calendar mark color of a category, from the theme (light and dark differ). */
@Composable
@ReadOnlyComposable
fun categoryColor(category: CareCategory): Color {
    val colors = DogTrackerTheme.extendedColors
    return when (category) {
        CareCategory.MEDS -> colors.categoryMeds
        CareCategory.CARE -> colors.categoryCare
        CareCategory.VET -> colors.categoryVet
        CareCategory.WEIGHT -> colors.categoryWeight
    }
}
