package com.example.dogtracker.ui.voice

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.parser.ProcedureRef
import com.example.dogtracker.parser.SpanKind
import com.example.dogtracker.ui.components.ShortDateFormatter
import com.example.dogtracker.ui.components.builtInProcedureName
import com.example.dogtracker.ui.components.procedureIcon
import com.example.dogtracker.ui.components.parseKgToGrams
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.voice.VoiceMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

// region Formatting shared with the "Записал: …" snackbar

/** "сегодня", "вчера" or "28 дек". */
@Composable
internal fun dayText(date: LocalDate, today: LocalDate, dates: ShortDateFormatter): String = when (date) {
    today -> stringResource(R.string.due_today)
    today.minusDays(1) -> stringResource(R.string.due_yesterday)
    else -> dates.dayMonth(date, today)
}

/** "18,6 кг". */
@Composable
internal fun kgText(grams: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.weight_kg, String.format(locale, "%.1f", grams / 1000.0))
}

/** The procedure's display name, from the DB type when it exists. */
@Composable
internal fun draftProcedureName(draft: Draft, types: List<ProcedureType>): String {
    val ref = draft.procedure ?: return ""
    val type = RecordRepository.resolve(ref, types)
    return when {
        type != null -> procedureName(type)
        ref is ProcedureRef.BuiltIn -> stringResource(builtInProcedureName(BuiltInProcedure.valueOf(ref.kind.name)))
        else -> ""
    }
}

internal fun timeFormatter(locale: Locale) = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

/** "вчера, 31 дек, 20:00"; the time only when it was said or picked. */
@Composable
private fun whenText(draft: Draft, today: LocalDate, dates: ShortDateFormatter): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = draft.at.toLocalDate()
    val parts = buildList {
        if (date == today || date == today.minusDays(1)) add(dayText(date, today, dates))
        add(dates.dayMonth(date, today))
        if (draft.timeSaid) add(timeFormatter(locale).format(draft.at))
    }
    return parts.joinToString(stringResource(R.string.date_time_separator))
}

// endregion

/** Mockup 3: the phrase with highlighted parts, a card per draft, "Исправить" and "Сохранить N записей". */
@Composable
internal fun ConfirmContent(review: Review, types: List<ProcedureType>, actions: VoiceSheetActions) {
    var editingDate by rememberSaveable { mutableStateOf<Int?>(null) }
    var editingDrug by rememberSaveable { mutableStateOf<Int?>(null) }

    Text(
        text = stringResource(R.string.voice_confirm_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(Dimens.space16))
    Text(
        text = highlightedPhrase(review.phrase, review.drafts.map { it.draft }),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(Dimens.space16))

    review.drafts.forEachIndexed { index, item ->
        DraftCard(
            item = item,
            review = review,
            types = types,
            onToggle = { actions.onToggleDraft(index) },
            onEditDate = { editingDate = index },
            onEditDrug = { editingDrug = index },
        )
        Spacer(Modifier.height(Dimens.space12))
    }

    if (review.correctionMissed) {
        Text(
            text = stringResource(R.string.voice_correction_missed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(Dimens.space12))
    }

    val count = review.drafts.count { it.selected }
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12), modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = actions.onCorrect,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.heightIn(min = 56.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = Dimens.space20, vertical = Dimens.space16),
            ) {
                Icon(painterResource(if (review.source == EventSource.TEXT) R.drawable.ic_keyboard else R.drawable.ic_mic), null)
                Spacer(Modifier.width(Dimens.space8))
                Text(stringResource(R.string.voice_fix), style = MaterialTheme.typography.titleMedium)
            }
        }
        Button(
            onClick = actions.onSaveReview,
            enabled = count > 0,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 56.dp),
        ) {
            Text(
                text = pluralStringResource(R.plurals.voice_save_records, count, count),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(Dimens.space12))
    Text(
        text = stringResource(
            if (review.source == EventSource.TEXT) R.string.voice_confirm_hint_text else R.string.voice_confirm_hint_voice
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )

    editingDate?.let { index ->
        review.drafts.getOrNull(index)?.let { item ->
            DateTimeDialog(
                initial = item.draft.at,
                onPicked = { date, time ->
                    actions.onDraftDate(index, date, time)
                    editingDate = null
                },
                onDismiss = { editingDate = null },
            )
        }
    }
    editingDrug?.let { index ->
        review.drafts.getOrNull(index)?.let { item ->
            val takesDrug = item.draft.takesDrug(types)
            TextFieldDialog(
                title = stringResource(if (takesDrug) R.string.voice_drug else R.string.procedure_note),
                hint = stringResource(if (takesDrug) R.string.voice_drug_hint else R.string.procedure_note_hint),
                initial = if (takesDrug) item.draft.drug.orEmpty() else item.draft.groomingNote.orEmpty(),
                onDone = {
                    if (takesDrug) actions.onDraftDrug(index, it) else actions.onDraftNote(index, it)
                    editingDrug = null
                },
                onDismiss = { editingDrug = null },
            )
        }
    }
}

/** Type, date, value and drug each get their own background, like the mockup. */
@Composable
private fun highlightedPhrase(phrase: String, drafts: List<Draft>): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val extended = DogTrackerTheme.extendedColors
    val spans = drafts.flatMap { it.spans }
        .filter { it.start >= 0 && it.end <= phrase.length && it.start < it.end }
        .distinct()
    val quoted = stringResource(R.string.quoted, phrase)
    val offset = quoted.indexOf(phrase)
    return AnnotatedString(
        text = quoted,
        spanStyles = spans.map { span ->
            val background = when (span.kind) {
                SpanKind.TYPE -> colors.primaryContainer
                SpanKind.DATE -> colors.errorContainer
                SpanKind.VALUE -> extended.positiveContainer
                SpanKind.DRUG -> colors.surfaceVariant
            }
            // Shifted past the opening quote.
            AnnotatedString.Range(SpanStyle(background = background), span.start + offset, span.end + offset)
        },
    )
}

@Composable
private fun DraftCard(
    item: ReviewDraft,
    review: Review,
    types: List<ProcedureType>,
    onToggle: () -> Unit,
    onEditDate: () -> Unit,
    onEditDrug: () -> Unit,
) {
    val draft = item.draft
    val dates = rememberShortDateFormatter()
    val colors = MaterialTheme.colorScheme
    val extended = DogTrackerTheme.extendedColors
    val future = draft.at.toLocalDate().isAfter(review.today)
    val title = when (draft.kind) {
        DraftKind.PROCEDURE -> draftProcedureName(draft, types)
        DraftKind.WEIGHT -> stringResource(R.string.voice_weight_title, draft.weightGrams?.let { kgText(it) }.orEmpty())
        else -> stringResource(R.string.voice_draft_note)
    }
    val type = draft.procedure?.let { RecordRepository.resolve(it, types) }
    val (icon, iconBackground, iconTint) = when (draft.kind) {
        DraftKind.PROCEDURE -> Triple(type?.let { procedureIcon(it) } ?: R.drawable.ic_procedure, colors.primaryContainer, colors.primary)
        DraftKind.WEIGHT -> Triple(R.drawable.ic_weight, extended.positiveContainer, extended.positive)
        else -> Triple(R.drawable.ic_note, colors.surfaceVariant, colors.onSurfaceVariant)
    }

    Surface(shape = DogShapes.card, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.alpha(if (item.selected) 1f else 0.5f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .toggleable(value = item.selected, role = Role.Checkbox, onValueChange = { onToggle() })
                    .padding(start = Dimens.cardPadding, end = Dimens.space4, top = Dimens.space12, bottom = Dimens.space12),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(iconBackground, DogShapes.icon),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = iconTint)
                }
                Spacer(Modifier.width(Dimens.space16))
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    WeightDelta(draft, review.lastWeightGrams)
                }
                Checkbox(checked = item.selected, onCheckedChange = null, modifier = Modifier.size(Dimens.minTouchTarget))
            }

            if (draft.kind == DraftKind.NOTE && draft.note != null) {
                Text(
                    text = draft.note!!,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = Dimens.cardPadding, end = Dimens.cardPadding, bottom = Dimens.space12),
                )
            }
            CardRow(
                label = stringResource(if (future && draft.kind == DraftKind.PROCEDURE) R.string.voice_plan_when else R.string.voice_when),
                value = whenText(draft, review.today, dates),
                onClick = onEditDate,
            )
            if (draft.kind == DraftKind.PROCEDURE) {
                // Medications and vaccinations have a drug; grooming has an optional note instead.
                val takesDrug = draft.takesDrug(types)
                val text = if (takesDrug) draft.drug else draft.groomingNote
                CardRow(
                    label = stringResource(if (takesDrug) R.string.voice_drug else R.string.procedure_note),
                    value = text ?: stringResource(R.string.voice_drug_add),
                    valueColor = if (text == null) colors.primary else colors.onSurface,
                    onClick = onEditDrug,
                )
                if (type != null && !future) {
                    val next = draft.at.toLocalDate().plusDays(type.intervalDays.toLong())
                    val days = ChronoUnit.DAYS.between(review.today, next).toInt()
                    val nextText = dates.dayMonth(next, review.today) +
                        if (days > 0) ", " + pluralStringResource(R.plurals.due_in_days, days, days) else ""
                    CardRow(label = stringResource(R.string.voice_next), value = nextText, onClick = null)
                }
            }
        }
    }
}

/** "+0,2 кг" next to the weight; in the warning color when it's a jump of 10% or more. */
@Composable
private fun WeightDelta(draft: Draft, lastWeightGrams: Int?) {
    val grams = draft.weightGrams ?: return
    val last = lastWeightGrams ?: return
    val delta = grams - last
    val locale = LocalConfiguration.current.locales[0]
    val sign = when {
        delta > 0 -> "+"
        delta < 0 -> "−"
        else -> "±"
    }
    val text = sign + stringResource(R.string.weight_kg, String.format(locale, "%.1f", abs(delta) / 1000.0))
    Spacer(Modifier.width(Dimens.space8))
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (DraftFlag.WEIGHT_JUMP in draft.flags) MaterialTheme.colorScheme.error else DogTrackerTheme.extendedColors.positive,
        softWrap = false,
    )
}

@Composable
private fun CardRow(label: String, value: String, onClick: (() -> Unit)?, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = Dimens.cardPadding))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = Dimens.minTouchTarget)
            .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(Dimens.space12))
        Text(
            text = if (onClick != null) stringResource(R.string.with_chevron, value) else value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** Date first, then the time; cancelling the time keeps the old one. [latest] limits the date (history edits). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateTimeDialog(
    initial: LocalDateTime,
    onPicked: (LocalDate?, LocalTime?) -> Unit,
    onDismiss: () -> Unit,
    latest: LocalDate? = null,
) {
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    val date = pickedDate
    if (date == null) {
        // DatePicker works in UTC milliseconds.
        val latestMillis = latest?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = latestMillis == null || utcTimeMillis <= latestMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = {
                    pickedDate = state.selectedDateMillis
                        ?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        ?: initial.toLocalDate()
                }) { Text(stringResource(R.string.voice_done)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
        ) {
            DatePicker(state = state)
        }
    } else {
        val context = LocalContext.current
        val state = rememberTimePickerState(
            initialHour = initial.hour,
            initialMinute = initial.minute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        AlertDialog(
            onDismissRequest = { onPicked(date, null) },
            confirmButton = {
                TextButton(onClick = { onPicked(date, LocalTime.of(state.hour, state.minute)) }) {
                    Text(stringResource(R.string.voice_done))
                }
            },
            dismissButton = { TextButton(onClick = { onPicked(date, null) }) { Text(stringResource(R.string.voice_cancel)) } },
            text = { TimePicker(state = state) },
        )
    }
}

/** Whether this procedure draft is recorded with a drug; unknown types keep the drug. */
private fun Draft.takesDrug(types: List<ProcedureType>): Boolean =
    procedure?.let { RecordRepository.resolve(it, types) }?.category?.takesDrug != false

/** A grooming draft's note; a word the parser took for a drug is saved as the note (RecordRepository). */
private val Draft.groomingNote: String?
    get() = note ?: drug

@Composable
internal fun TextFieldDialog(title: String, hint: String, initial: String, onDone: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(hint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone(text) }),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(text) }) { Text(stringResource(R.string.voice_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
    )
}

/** Mockup 4: "Не расслышал число. Какой вес?" with options, an exact field and "Сказать ещё раз". */
@Composable
internal fun ClarifyWeightContent(sheet: VoiceSheet.ClarifyWeight, voiceAvailable: Boolean, actions: VoiceSheetActions) {
    YouSaid(sheet.review.phrase)
    Text(
        text = stringResource(R.string.voice_clarify_weight_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(Dimens.space16))
    if (sheet.options.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12), modifier = Modifier.fillMaxWidth()) {
            sheet.options.forEachIndexed { index, grams ->
                val first = index == 0 && sheet.firstIsLast
                Surface(
                    onClick = { actions.onChooseWeight(grams) },
                    shape = DogShapes.field,
                    color = if (first) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (first) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(kgText(grams), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(Dimens.space8))
        Text(
            text = stringResource(
                when {
                    !sheet.firstIsLast -> R.string.voice_clarify_weight_caption_heard
                    sheet.options.size == 1 -> R.string.voice_clarify_weight_caption_last
                    else -> R.string.voice_clarify_weight_caption
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Dimens.space16))
    }

    var exact by rememberSaveable { mutableStateOf("") }
    val exactGrams = parseKgToGrams(exact)
    TextField(
        value = exact,
        onValueChange = { exact = it },
        prefix = { Text(stringResource(R.string.voice_exact) + "  ") },
        suffix = { Text(stringResource(R.string.voice_kg)) },
        placeholder = { sheet.review.lastWeightGrams?.let { Text(String.format(LocalConfiguration.current.locales[0], "%.1f", it / 1000.0)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { exactGrams?.let(actions.onChooseWeight) }),
        shape = DogShapes.field,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.background,
            unfocusedContainerColor = MaterialTheme.colorScheme.background,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        textStyle = MaterialTheme.typography.titleLarge,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Dimens.space16))
    if (exactGrams != null) {
        Button(
            onClick = { actions.onChooseWeight(exactGrams) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.voice_done), style = MaterialTheme.typography.titleMedium) }
    } else if (voiceAvailable && sheet.review.source == EventSource.VOICE) {
        Button(
            onClick = actions.onCorrect,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null)
            Spacer(Modifier.width(Dimens.space12))
            Text(stringResource(R.string.voice_say_again), style = MaterialTheme.typography.titleMedium)
        }
    }
    TextButton(
        onClick = actions.onClose,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.minTouchTarget),
    ) { Text(stringResource(R.string.voice_dont_save), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}


/** Nothing understood: keep the phrase as a note, say it again, or drop it. */
@Composable
internal fun ClarifyNothingContent(sheet: VoiceSheet.ClarifyNothing, actions: VoiceSheetActions) {
    YouSaid(sheet.phrase)
    Text(
        text = stringResource(R.string.voice_clarify_nothing_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(Dimens.space12))
    Text(
        text = stringResource(R.string.voice_clarify_nothing_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Dimens.space24))
    val again = if (sheet.source == EventSource.TEXT) {
        stringResource(R.string.voice_keyboard) to { actions.onKeyboard(sheet.phrase) }
    } else {
        stringResource(R.string.voice_say_again) to actions.onRetry
    }
    SheetButtons(primary = stringResource(R.string.voice_save_as_note) to actions.onSaveAsNote, secondary = again)
    TextButton(
        onClick = actions.onClose,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.minTouchTarget),
    ) { Text(stringResource(R.string.voice_dont_save), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun YouSaid(phrase: String) {
    Text(
        text = stringResource(R.string.voice_you_said, phrase),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Dimens.space12))
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun ConfirmPreview() {
    val phrase = "дал таблетку от клещей вчера вечером, вес восемнадцать шестьсот"
    val now = ZonedDateTime.of(LocalDateTime.of(2027, 1, 1, 12, 0), ZoneId.of("Asia/Tbilisi"))
    val result = PhraseParser.parse(phrase, ParserContext(now = now, lang = Lang.RU, lastWeightGrams = 18_400))
    val review = Review(phrase, result.drafts.map { ReviewDraft(it) }, EventSource.VOICE, now.toLocalDate(), 18_400)
    DogTrackerTheme {
        VoiceSheetContent(
            state = VoiceUiState(
                sheet = VoiceSheet.Confirm(review),
                mode = VoiceMode.ON_DEVICE,
                lang = Lang.RU,
                procedureTypes = listOf(ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.FLEA_TICK, intervalDays = 30)),
            ),
            actions = VoiceSheetActions(),
        )
    }
}
