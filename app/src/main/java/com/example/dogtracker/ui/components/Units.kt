package com.example.dogtracker.ui.components

import com.example.dogtracker.parser.Lang
import java.util.Locale
import kotlin.math.roundToInt

/** Upper bound for a typed dog weight; the parser uses the same limit for spoken ones. */
const val MAX_WEIGHT_KG = 200.0

/** "18,6" or "18.6" (kg) → 18600 g; null for anything that isn't a plausible weight. */
fun parseKgToGrams(text: String): Int? =
    text.trim().replace(',', '.').toDoubleOrNull()
        ?.takeIf { it > 0 && it <= MAX_WEIGHT_KG }
        ?.let { (it * 1000).roundToInt() }

/** The app language for parsing and recognition: Russian, or English for everything else. */
fun Locale.toLang(): Lang = if (language == "ru") Lang.RU else Lang.EN
