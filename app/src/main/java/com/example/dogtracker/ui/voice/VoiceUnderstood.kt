package com.example.dogtracker.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.parser.ProcedureRef
import com.example.dogtracker.ui.components.ShortDateFormatter
import com.example.dogtracker.ui.components.builtInProcedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.voice.VoiceMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * What the parser understood. A stand-in until step 7, which saves confident records right away
 * and shows the review / clarification sheets for the rest.
 */
@Composable
internal fun UnderstoodContent(sheet: VoiceSheet.Understood, actions: VoiceSheetActions) {
    val result = sheet.result
    val dates = rememberShortDateFormatter()
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()

    Text(
        text = stringResource(R.string.voice_understood_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(Dimens.space16))
    Text(
        text = highlighted(sheet.phrase, result.drafts),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(Dimens.space16))

    result.drafts.forEach { draft ->
        DraftSummary(draft, dates, locale, today)
        Spacer(Modifier.height(Dimens.space8))
    }
    if (result.drafts.isEmpty()) {
        val correction = result.dateCorrection
        val text = if (correction != null) {
            val parts = listOfNotNull(
                correction.date?.let { dates.dayMonth(it, today) },
                correction.time?.let { timeFormatter(locale).format(it) },
            )
            stringResource(R.string.voice_understood_correction, parts.joinToString(" "))
        } else {
            stringResource(R.string.voice_understood_nothing)
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(Dimens.space8))
    }

    Spacer(Modifier.height(Dimens.space8))
    val (confidenceText, confidenceColor) = when (result.confidence) {
        Confidence.HIGH -> stringResource(R.string.voice_confidence_high) to DogTrackerTheme.extendedColors.positive
        Confidence.MEDIUM -> stringResource(R.string.voice_confidence_medium) to MaterialTheme.colorScheme.primary
        Confidence.LOW -> stringResource(R.string.voice_confidence_low) to MaterialTheme.colorScheme.error
    }
    Text(confidenceText, style = MaterialTheme.typography.titleMedium, color = confidenceColor)
    Spacer(Modifier.height(Dimens.space8))
    Text(
        text = stringResource(R.string.voice_understood_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Dimens.space24))
    SheetButtons(
        primary = stringResource(R.string.voice_done) to actions.onClose,
        secondary = if (sheet.source == EventSource.TEXT) {
            stringResource(R.string.voice_understood_edit) to { actions.onKeyboard(sheet.phrase) }
        } else {
            stringResource(R.string.voice_again) to actions.onRetry
        },
    )
}

@Composable
private fun highlighted(phrase: String, drafts: List<Draft>): AnnotatedString {
    val style = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    val spans = drafts.flatMap { it.spans }.filter { it.start in 0..it.end && it.end <= phrase.length }
    return AnnotatedString(
        text = phrase,
        spanStyles = spans.map { AnnotatedString.Range(style, it.start, it.end) },
    )
}

@Composable
private fun DraftSummary(draft: Draft, dates: ShortDateFormatter, locale: Locale, today: LocalDate) {
    val title = when (draft.kind) {
        DraftKind.PROCEDURE -> when (val procedure = draft.procedure) {
            is ProcedureRef.BuiltIn -> stringResource(builtInProcedureName(BuiltInProcedure.valueOf(procedure.kind.name)))
            is ProcedureRef.Custom, null -> stringResource(R.string.voice_draft_custom)
        }
        DraftKind.WEIGHT -> stringResource(R.string.voice_draft_weight)
        DraftKind.NOTE -> stringResource(R.string.voice_draft_note)
        DraftKind.PROFILE -> stringResource(R.string.voice_draft_profile)
    }
    val details = buildList {
        add(whenText(draft, dates, locale, today))
        if (draft.kind == DraftKind.WEIGHT) {
            add(
                draft.weightGrams
                    ?.let { stringResource(R.string.weight_kg, String.format(locale, "%.1f", it / 1000.0)) }
                    ?: stringResource(R.string.voice_draft_no_value)
            )
        }
        draft.rawValue?.let(::add)
        draft.drug?.let(::add)
        draft.profile?.let { profile ->
            listOfNotNull(profile.name, profile.breed, profile.birthDate?.toString()).forEach(::add)
        }
    }
    val flags = draft.flags.map { flagText(it) }

    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background, DogShapes.field)
            .padding(Dimens.space12)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = details.joinToString(stringResource(R.string.list_separator)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (flags.isNotEmpty()) {
            Text(
                text = flags.joinToString(stringResource(R.string.list_separator)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun whenText(draft: Draft, dates: ShortDateFormatter, locale: Locale, today: LocalDate): String {
    if (!draft.dateSaid && !draft.timeSaid) return stringResource(R.string.voice_draft_now)
    val date = dates.dayMonth(draft.at.toLocalDate(), today)
    return if (draft.timeSaid) "$date, ${timeFormatter(locale).format(draft.at)}" else date
}

private fun timeFormatter(locale: Locale) = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

@Composable
private fun flagText(flag: DraftFlag): String = stringResource(
    when (flag) {
        DraftFlag.FUTURE -> R.string.voice_flag_future
        DraftFlag.NEW_WORD -> R.string.voice_flag_new_word
        DraftFlag.WEIGHT_JUMP -> R.string.voice_flag_weight_jump
        DraftFlag.MISSING_VALUE -> R.string.voice_flag_missing_value
        DraftFlag.IMPLICIT_TYPE -> R.string.voice_flag_implicit_type
    }
)

@Preview(showBackground = true)
@Composable
private fun UnderstoodPreview() {
    val phrase = "дал таблетку от клещей вчера вечером, вес 18 и 6"
    val context = ParserContext(
        now = ZonedDateTime.of(LocalDateTime.of(LocalDate.of(2027, 1, 1), LocalTime.NOON), ZoneId.of("Asia/Tbilisi")),
        lang = Lang.RU,
        lastWeightGrams = 18_400,
    )
    DogTrackerTheme {
        VoiceSheetContent(
            state = VoiceUiState(
                sheet = VoiceSheet.Understood(phrase, PhraseParser.parse(phrase, context), emptyList(), EventSource.VOICE),
                mode = VoiceMode.ON_DEVICE,
                lang = Lang.RU,
            ),
            actions = VoiceSheetActions(),
        )
    }
}
