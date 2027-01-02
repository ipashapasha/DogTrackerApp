package com.example.dogtracker.ui.scan

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.dogtracker.R
import com.example.dogtracker.ui.components.UndoSnackbarEffect

/** "Профиль обновлён, из паспорта добавлено 3 записи" with an undo, after the scan closed. */
@Composable
fun PassportImportSnackbarEffect(
    message: PassportImportMessage?,
    snackbarHostState: SnackbarHostState,
    onUndo: (PassportImportMessage) -> Unit,
    onDismissed: (PassportImportMessage) -> Unit,
) {
    if (message == null) return
    val text = when {
        message.import.profileChanged && message.records > 0 ->
            pluralStringResource(R.plurals.scan_imported_both, message.records, message.records)
        message.import.profileChanged -> stringResource(R.string.scan_imported_profile)
        else -> pluralStringResource(R.plurals.scan_imported_records, message.records, message.records)
    }
    UndoSnackbarEffect(message, text, snackbarHostState, onUndo, onDismissed)
}
