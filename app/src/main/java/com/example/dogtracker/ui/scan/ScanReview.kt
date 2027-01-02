package com.example.dogtracker.ui.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.domain.passport.FieldReview
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.domain.passport.PassportReview
import com.example.dogtracker.domain.passport.TreatmentReview
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.ui.components.SectionHeader
import com.example.dogtracker.ui.components.birthDateText
import com.example.dogtracker.ui.components.builtInProcedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The kinds a passport treatment can be recorded as. */
private val treatmentKinds = listOf(ProcedureKind.VACCINE, ProcedureKind.DEWORM, ProcedureKind.FLEA_TICK)

/**
 * What the passport gave, to check before saving: profile fields (with the current value when
 * one would be replaced) and vaccinations and treatments. Tapping a row corrects it.
 */
@Composable
fun ScanReviewContent(
    review: PassportReview,
    saving: Boolean,
    actions: ScanActions,
    modifier: Modifier = Modifier,
    /** From onboarding the review fills its form ("Заполнить") rather than saving. */
    fillsForm: Boolean = false,
    /** Pages (indices) that gave almost no text: suggested for a retake. */
    unreadablePages: List<Int> = emptyList(),
    /** The on-device model read the handwriting too. */
    handwritingRead: Boolean = false,
    aiOffer: AiOffer? = null,
) {
    var editingField by rememberSaveable { mutableStateOf<PassportField?>(null) }
    var editingTreatment by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = Dimens.screenEdge, end = Dimens.screenEdge, top = Dimens.space24, bottom = Dimens.space16),
            modifier = Modifier.weight(1f),
        ) {
            item {
                Text(
                    text = stringResource(R.string.scan_review_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.padding(top = Dimens.space8))
                Text(
                    text = stringResource(
                        when {
                            review.isEmpty -> R.string.scan_review_nothing
                            handwritingRead -> R.string.scan_review_hint_ai
                            else -> R.string.scan_review_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (unreadablePages.isNotEmpty()) {
                    Spacer(Modifier.padding(top = Dimens.space12))
                    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.scan_review_unreadable, unreadablePages.joinToString { "${it + 1}" }),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(Dimens.cardPadding),
                        )
                    }
                }
                aiOffer?.let {
                    Spacer(Modifier.padding(top = Dimens.space12))
                    AiOfferCard(it, onDownload = actions.onDownloadModel, onRecognizeAgain = actions.onRecognizeAgain)
                }
            }
            if (review.fields.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.scan_review_profile), modifier = Modifier.padding(top = Dimens.space24, bottom = Dimens.space12)) }
                item {
                    ReviewCard(review.fields) { field ->
                        FieldRow(field, onToggle = { actions.onToggleField(field.field) }, onEdit = { editingField = field.field })
                    }
                }
            }
            if (review.treatments.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.scan_review_treatments), modifier = Modifier.padding(top = Dimens.space24, bottom = Dimens.space12)) }
                item {
                    ReviewCard(review.treatments) { treatment ->
                        TreatmentRow(
                            treatment = treatment,
                            today = review.today,
                            onToggle = { actions.onToggleTreatment(treatment.id) },
                            onEdit = { editingTreatment = treatment.id },
                        )
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.space12),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenEdge, vertical = Dimens.space12),
        ) {
            OutlinedButton(
                onClick = actions.onBackToPages,
                enabled = !saving,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Dimens.minTouchTarget),
            ) { Text(stringResource(R.string.scan_recognized_back)) }
            Button(
                onClick = actions.onSaveReview,
                enabled = review.canSave && !saving,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Dimens.minTouchTarget),
            ) { Text(stringResource(if (fillsForm) R.string.scan_review_fill else R.string.scan_review_save)) }
        }
    }

    editingField?.let { field ->
        review.field(field)?.let { current ->
            FieldDialog(
                field = current,
                today = review.today,
                onDone = { value ->
                    actions.onEditField(field, value)
                    editingField = null
                },
                onDismiss = { editingField = null },
            )
        }
    }
    editingTreatment?.let { id ->
        review.treatments.firstOrNull { it.id == id }?.let { treatment ->
            TreatmentDialog(
                treatment = treatment,
                today = review.today,
                onDone = { kind, drug, date ->
                    actions.onEditTreatment(id, kind, drug, date)
                    editingTreatment = null
                },
                onDismiss = { editingTreatment = null },
            )
        }
    }
}

/** Offers the on-device model for handwriting: download (by the system), its progress, then a re-read. */
@Composable
private fun AiOfferCard(offer: AiOffer, onDownload: () -> Unit, onRecognizeAgain: () -> Unit) {
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(Dimens.space8)) {
            val text = when (offer) {
                AiOffer.Downloadable -> stringResource(R.string.scan_ai_offer)
                is AiOffer.Downloading -> offer.fraction
                    ?.let { stringResource(R.string.scan_ai_downloading_percent, (it * 100).toInt()) }
                    ?: stringResource(R.string.scan_ai_downloading)
                AiOffer.Ready -> stringResource(R.string.scan_ai_ready)
                AiOffer.Failed -> stringResource(R.string.scan_ai_failed)
            }
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            when (offer) {
                AiOffer.Downloadable, AiOffer.Failed -> Button(onClick = onDownload) {
                    Text(stringResource(if (offer == AiOffer.Failed) R.string.scan_ai_retry else R.string.scan_ai_download))
                }
                is AiOffer.Downloading -> offer.fraction
                    ?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                    ?: LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                AiOffer.Ready -> Button(onClick = onRecognizeAgain) { Text(stringResource(R.string.scan_ai_recognize_again)) }
            }
        }
    }
}

@Composable
private fun <T> ReviewCard(items: List<T>, row: @Composable (T) -> Unit) {
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            items.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = Dimens.cardPadding))
                row(item)
            }
        }
    }
}

private fun PassportField.label() = when (this) {
    PassportField.NAME -> R.string.profile_name
    PassportField.BREED -> R.string.profile_breed
    PassportField.BIRTH_DATE -> R.string.profile_birth
    PassportField.CHIP -> R.string.profile_chip
    PassportField.TATTOO -> R.string.profile_tattoo
}

/** How a field's stored value reads: dates in words, the chip in groups of three. */
@Composable
private fun displayValue(field: PassportField, value: String): String = when (field) {
    PassportField.BIRTH_DATE -> runCatching { LocalDate.parse(value) }.getOrNull()?.let { birthDateText(it, dayKnown = true) } ?: value
    PassportField.CHIP -> PetIdentifiers.displayChip(value)
    else -> value
}

/**
 * Checkbox plus a tappable value; the checkbox and the text are separate targets. [description]
 * tells TalkBack what the checkbox saves ("Порода: Австралийская овчарка").
 */
@Composable
private fun ReviewRow(checked: Boolean, description: String, onToggle: () -> Unit, onEdit: () -> Unit, content: @Composable () -> Unit) {
    // Its own semantics node, so the row's checkbox and text stay together.
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().semantics { }) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            modifier = Modifier
                .padding(start = Dimens.space4)
                .semantics { contentDescription = description },
        )
        Column(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = stringResource(R.string.dog_edit), onClick = onEdit)
                .heightIn(min = 56.dp)
                .padding(end = Dimens.cardPadding, top = Dimens.space12, bottom = Dimens.space12),
            verticalArrangement = Arrangement.Center,
        ) { content() }
    }
}

@Composable
private fun FieldRow(field: FieldReview, onToggle: () -> Unit, onEdit: () -> Unit) {
    val label = stringResource(field.field.label())
    val value = displayValue(field.field, field.value)
    ReviewRow(checked = field.apply, description = stringResource(R.string.scan_review_item, label, value), onToggle = onToggle, onEdit = onEdit) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        field.current?.let {
            Text(
                stringResource(R.string.scan_review_now, displayValue(field.field, it)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (field.needsCheck) {
            Text(stringResource(R.string.scan_review_check), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun TreatmentRow(treatment: TreatmentReview, today: LocalDate, onToggle: () -> Unit, onEdit: () -> Unit) {
    val dates = rememberShortDateFormatter()
    val kind = stringResource(builtInProcedureName(BuiltInProcedure.valueOf(treatment.kind.name)))
    val date = treatment.date?.let { dates.dayMonth(it, today) } ?: stringResource(R.string.scan_review_pick_date)
    ReviewRow(
        checked = treatment.selected,
        description = stringResource(R.string.scan_review_item, kind, "${treatment.drug}, $date"),
        onToggle = onToggle,
        onEdit = onEdit,
    ) {
        Text(kind, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(treatment.drug, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        when {
            treatment.date == null -> Text(
                stringResource(R.string.scan_review_pick_date),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            else -> Text(
                dates.dayMonth(treatment.date, today) +
                    if (treatment.alreadyRecorded) stringResource(R.string.list_separator) + stringResource(R.string.scan_review_already) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FieldDialog(field: FieldReview, today: LocalDate, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    if (field.field == PassportField.BIRTH_DATE) {
        PastDateDialog(
            initial = runCatching { LocalDate.parse(field.value) }.getOrNull(),
            yearHint = null,
            today = today,
            onPicked = { onDone(it.toString()) },
            onDismiss = onDismiss,
        )
        return
    }
    val shown = displayValue(field.field, field.value)
    var text by rememberSaveable { mutableStateOf(shown) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(field.field.label())) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (field.field == PassportField.CHIP) KeyboardType.Number else KeyboardType.Text,
                    capitalization = if (field.field == PassportField.TATTOO) KeyboardCapitalization.Characters else KeyboardCapitalization.Words,
                ),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(text) }) { Text(stringResource(R.string.voice_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
    )
}

@Composable
private fun TreatmentDialog(
    treatment: TreatmentReview,
    today: LocalDate,
    onDone: (ProcedureKind, String, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    val dates = rememberShortDateFormatter()
    var kind by rememberSaveable { mutableStateOf(treatment.kind) }
    var drug by rememberSaveable { mutableStateOf(treatment.drug) }
    var date by rememberSaveable { mutableStateOf(treatment.date) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scan_treatment_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.space12)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space8)) {
                    treatmentKinds.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(stringResource(builtInProcedureName(BuiltInProcedure.valueOf(option.name)))) },
                        )
                    }
                }
                OutlinedTextField(
                    value = drug,
                    onValueChange = { drug = it },
                    label = { Text(stringResource(R.string.voice_drug)) },
                    singleLine = true,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickingDate = true }
                        .heightIn(min = Dimens.minTouchTarget),
                ) {
                    Text(stringResource(R.string.voice_when), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(Dimens.space12))
                    Text(
                        text = date?.let { dates.dayMonth(it, today) } ?: stringResource(R.string.scan_review_pick_date),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (date == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(kind, drug, date) }) { Text(stringResource(R.string.voice_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
    )

    if (pickingDate) {
        PastDateDialog(
            initial = date,
            yearHint = treatment.yearHint,
            today = today,
            onPicked = {
                date = it
                pickingDate = false
            },
            onDismiss = { pickingDate = false },
        )
    }
}

/** A date up to [today]; opens on [initial], or in [yearHint] when only the year was read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PastDateDialog(initial: LocalDate?, yearHint: Int?, today: LocalDate, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val todayMillis = today.millis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.millis(),
        initialDisplayedMonthMillis = (initial ?: yearHint?.let { LocalDate.of(it, 1, 1) })?.millis() ?: todayMillis,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } },
            ) { Text(stringResource(R.string.voice_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}
