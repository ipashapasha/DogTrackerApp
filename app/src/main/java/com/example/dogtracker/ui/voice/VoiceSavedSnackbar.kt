package com.example.dogtracker.ui.voice

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.dogtracker.R
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.components.showUndo

/** "Записал: купание, вчера. Следующий раз — 21 янв" / "Отменить" after a voice or typed record. */
@Composable
fun VoiceSavedSnackbarEffect(
    message: SavedMessage?,
    snackbarHostState: SnackbarHostState,
    onUndo: (SavedMessage) -> Unit,
    onDismissed: (SavedMessage) -> Unit,
) {
    if (message == null) return
    val text = savedText(message)
    val action = stringResource(R.string.undo_action)
    val accessibilityManager = LocalAccessibilityManager.current
    val currentOnUndo by rememberUpdatedState(onUndo)
    val currentOnDismissed by rememberUpdatedState(onDismissed)

    LaunchedEffect(message) {
        if (snackbarHostState.showUndo(text, action, accessibilityManager)) {
            currentOnUndo(message)
        } else {
            currentOnDismissed(message)
        }
    }
}

@Composable
private fun savedText(message: SavedMessage): String {
    val item = message.items.singleOrNull()
        ?: return pluralStringResource(R.plurals.voice_saved_many, message.items.size, message.items.size)
    val dates = rememberShortDateFormatter()
    val locale = LocalConfiguration.current.locales[0]
    val date = item.draft.at.toLocalDate()
    val day = dayText(date, message.today, dates)
    return when (item.draft.kind) {
        DraftKind.PROCEDURE -> {
            val rawName = item.type?.let { draftProcedureName(item.draft, listOf(it)) }.orEmpty()
            // Built-in names are title-cased; mid-sentence they read better in lower case.
            val name = if (item.type?.builtIn != null) rawName.replaceFirstChar { it.lowercase(locale) } else rawName
            if (item.isPlan) {
                stringResource(R.string.voice_saved_plan, name, dates.dayMonth(date, message.today))
            } else {
                val next = item.nextDue ?: date.plusDays((item.type?.intervalDays ?: 0).toLong())
                stringResource(R.string.voice_saved_procedure, name, day, dates.dayMonth(next, message.today))
            }
        }
        DraftKind.WEIGHT -> stringResource(R.string.voice_saved_weight, kgText(item.draft.weightGrams ?: 0), day)
        DraftKind.NOTE, DraftKind.PROFILE -> stringResource(R.string.voice_saved_note, day)
    }
}
