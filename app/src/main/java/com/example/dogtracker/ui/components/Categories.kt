package com.example.dogtracker.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory

@StringRes
fun categoryName(category: CareCategory): Int = when (category) {
    CareCategory.MEDS -> R.string.category_meds
    CareCategory.CARE -> R.string.category_care
    CareCategory.VET -> R.string.category_vet
    CareCategory.WEIGHT -> R.string.category_weight
}

/**
 * What a custom procedure can be marked with: pet care first, then general ones. All are in
 * Emoji 13 or older, so every phone from Android 11 (minSdk) draws them.
 */
val ProcedureEmojiChoices = listOf(
    "💊", "💉", "🩺", "🩹", "🌡️", "🏥",
    "🦷", "🪥", "👂", "👁️", "🐾", "🦴",
    "🧴", "🧼", "✂️", "🛁", "🚿", "🍖",
    "🥣", "💧", "🚶", "🎾", "🧸", "⚖️",
    "🦟", "🪱", "🐕", "🐈", "❤️", "⭐",
)

/**
 * A procedure's emoji before its name in a list; a fixed width keeps the names lined up.
 * Decorative: the row's text already names the procedure.
 */
@Composable
fun ProcedureEmoji(emoji: String, modifier: Modifier = Modifier, size: TextUnit = 20.sp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .widthIn(min = 28.dp)
            .clearAndSetSemantics {},
    ) {
        Text(text = emoji, fontSize = size)
    }
}
