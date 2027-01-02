package com.example.dogtracker.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.dogtracker.R
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.ui.components.parseKgToGrams
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.voice.DateTimeDialog
import com.example.dogtracker.ui.voice.dayText
import com.example.dogtracker.ui.voice.timeFormatter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Edits the date and time and, depending on the kind, the drug (medications, vaccinations),
 * an optional note (grooming), the weight or the note text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryEditSheet(
    item: HistoryItem,
    today: LocalDate,
    onSave: (at: LocalDateTime, drug: String?, weightGrams: Int?, note: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val event = item.event
    val locale = LocalConfiguration.current.locales[0]
    val dates = rememberShortDateFormatter()
    var at by remember(event.id) { mutableStateOf(item.localAt) }
    var drug by remember(event.id) { mutableStateOf(event.drug.orEmpty()) }
    var weight by remember(event.id) {
        mutableStateOf(event.weightGrams?.let { String.format(locale, "%.1f", it / 1000.0) }.orEmpty())
    }
    var note by remember(event.id) { mutableStateOf(item.noteText.orEmpty()) }
    var pickingDate by remember { mutableStateOf(false) }

    val grams = parseKgToGrams(weight)
    val valid = when (event.kind) {
        EventKind.WEIGHT -> grams != null
        EventKind.NOTE -> note.isNotBlank()
        EventKind.PROCEDURE -> true
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = DogShapes.sheet,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Dimens.space20, end = Dimens.space20, bottom = Dimens.space24),
        ) {
            Text(
                text = stringResource(R.string.history_edit_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Dimens.space4))
            Text(
                text = historyTitle(item),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Dimens.space16))

            val whenText = listOf(dayText(at.toLocalDate(), today, dates), timeFormatter(locale).format(at))
                .joinToString(stringResource(R.string.date_time_separator))
            Surface(shape = DogShapes.field, color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable { pickingDate = true }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Dimens.space16),
                ) {
                    Text(
                        text = stringResource(R.string.voice_when),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.with_chevron, whenText),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(Dimens.space12))

            when (event.kind) {
                EventKind.PROCEDURE -> if (!item.showsDrug) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.procedure_note)) },
                        placeholder = { Text(stringResource(R.string.procedure_note_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else OutlinedTextField(
                    value = drug,
                    onValueChange = { drug = it },
                    label = { Text(stringResource(R.string.voice_drug)) },
                    placeholder = { Text(stringResource(R.string.voice_drug_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                EventKind.WEIGHT -> OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text(stringResource(R.string.history_weight_field)) },
                    suffix = { Text(stringResource(R.string.voice_kg)) },
                    singleLine = true,
                    isError = grams == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                EventKind.NOTE -> OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.history_note_field)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(Dimens.space24))

            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { close(onDismiss) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = Dimens.minTouchTarget),
                ) { Text(stringResource(R.string.voice_cancel)) }
                Button(
                    onClick = {
                        close {
                            onSave(
                                at,
                                // Grooming: an old remark saved as a drug has moved into the note, so the drug clears.
                                when {
                                    item.showsDrug -> drug
                                    event.kind == EventKind.PROCEDURE -> ""
                                    else -> null
                                },
                                grams.takeIf { event.kind == EventKind.WEIGHT },
                                note.takeIf { event.kind == EventKind.NOTE || (event.kind == EventKind.PROCEDURE && !item.showsDrug) },
                            )
                        }
                    },
                    enabled = valid,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = Dimens.minTouchTarget),
                ) { Text(stringResource(R.string.history_save)) }
            }
        }
    }

    if (pickingDate) {
        DateTimeDialog(
            initial = at,
            latest = today,
            onPicked = { date, time ->
                at = (date ?: at.toLocalDate()).atTime(time ?: at.toLocalTime())
                pickingDate = false
            },
            onDismiss = { pickingDate = false },
        )
    }
}
