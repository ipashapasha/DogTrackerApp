package com.example.dogtracker.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.repo.PassportImportRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.domain.passport.PassportReview
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.ui.dog.ProfileField
import com.example.dogtracker.ui.dog.ProfileFormState
import com.example.dogtracker.ui.voice.CaptureMode
import com.example.dogtracker.ui.voice.CapturedPhrase
import com.example.dogtracker.voice.pickBestParse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

enum class OnboardingStep { PROFILE, LAST_DONE }

/**
 * When a procedure was last done: said (VOICE), picked (TAP) or read from the passport (SCAN)
 * during onboarding; no entry = "не помню".
 */
data class LastDone(val date: LocalDate, val source: EventSource) {
    /** Filled in by voice or the scan rather than picked: shown in the accent color. */
    val filledIn get() = source != EventSource.TAP
}

data class LastDoneRow(val type: ProcedureType, val lastDone: LastDone?)

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.PROFILE,
    /** The last phrase, shown as "Вы сказали". */
    val phrase: String? = null,
    val rows: List<LastDoneRow> = emptyList(),
    val today: LocalDate,
)

class OnboardingViewModel(
    private val dogRepository: DogRepository,
    private val eventRepository: EventRepository,
    records: RecordRepository,
    private val parserContexts: ParserContextRepository,
    private val settingsRepository: SettingsRepository,
    private val passportImports: PassportImportRepository,
    currentDate: Flow<LocalDate>,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) : ViewModel() {

    /** Compose state, so the fields and the voice results share one source. */
    val form = ProfileFormState()

    private val step = MutableStateFlow(OnboardingStep.PROFILE)
    private val phrase = MutableStateFlow<String?>(null)
    private val lastDone = MutableStateFlow<Map<Long, LastDone>>(emptyMap())

    /** The vaccinations and treatments of a passport scan, saved with the profile on "Готово". */
    private var scanned: PassportReview? = null

    /** Null while loading; true until the profile has a name or onboarding was skipped. */
    val show: StateFlow<Boolean?> = combine(settingsRepository.onboardingDone, dogRepository.observeDog()) { done, dog ->
        !done && dog.name.isBlank()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val uiState: StateFlow<OnboardingUiState> = combine(
        step,
        phrase,
        lastDone,
        records.observeProcedureTypes(),
        currentDate,
    ) { step, phrase, lastDone, types, today ->
        OnboardingUiState(step, phrase, types.map { LastDoneRow(it, lastDone[it.id]) }, today)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState(today = LocalDate.now(zone())))

    /** A phrase captured by the voice sheet: fills the profile fields, or the last-done dates on step 2. */
    fun onPhrase(captured: CapturedPhrase, lang: Lang) {
        viewModelScope.launch {
            when (captured.mode) {
                CaptureMode.PROFILE -> applyProfile(captured.hypotheses, lang)
                CaptureMode.LAST_DONE -> applyLastDone(captured.hypotheses, lang)
            }
        }
    }

    private suspend fun applyProfile(hypotheses: List<String>, lang: Lang) {
        val text = hypotheses.firstOrNull() ?: return
        val profile = PhraseParser.parse(text, parserContexts.context(lang, expectProfile = true))
            .drafts.firstOrNull()?.profile ?: return
        phrase.value = text
        // Only what was said changes, so the profile can be told in several phrases.
        profile.name?.let { form.name = it; form.voiceFilled += ProfileField.NAME }
        profile.breed?.let { form.breed = it; form.voiceFilled += ProfileField.BREED }
        profile.birthDate?.let {
            form.birthDate = it
            form.birthDayKnown = profile.birthDayKnown
            form.voiceFilled += ProfileField.BIRTH
        }
        profile.weightGrams?.let {
            form.weight = String.format(Locale.getDefault(), "%.1f", it / 1000.0)
            form.voiceFilled += ProfileField.WEIGHT
        }
    }

    private suspend fun applyLastDone(hypotheses: List<String>, lang: Lang) {
        val context = parserContexts.context(lang)
        val parses = hypotheses.map { PhraseParser.parse(it, context) }
        val best = pickBestParse(parses) ?: return
        phrase.value = hypotheses[best]
        val types = uiState.value.rows.map { it.type }
        val found = parses[best].drafts
            .filter { it.kind == DraftKind.PROCEDURE && !it.at.toLocalDate().isAfter(context.today) }
            .mapNotNull { draft -> draft.procedure?.let { RecordRepository.resolve(it, types) }?.let { it.id to draft.at.toLocalDate() } }
        lastDone.update { current -> current + found.associate { (id, date) -> id to LastDone(date, EventSource.VOICE) } }
    }

    fun setLastDone(typeId: Long, date: LocalDate?) = lastDone.update { current ->
        if (date == null) current - typeId else current + (typeId to LastDone(date, EventSource.TAP))
    }

    /**
     * A checked passport scan: its profile fields fill the form (marked as filled), and each
     * procedure's latest treatment becomes its "last done" on step 2. The whole history is
     * saved on "Готово".
     */
    fun applyScan(review: PassportReview) {
        review.fieldsToApply.forEach { field ->
            when (field.field) {
                PassportField.NAME -> form.name = field.value
                PassportField.BREED -> form.breed = field.value
                PassportField.BIRTH_DATE -> {
                    form.birthDate = LocalDate.parse(field.value)
                    form.birthDayKnown = true
                }
                PassportField.CHIP -> form.chipNumber = PetIdentifiers.displayChip(field.value)
                PassportField.TATTOO -> form.tattooNumber = field.value
            }
            form.voiceFilled -= field.field.formField()
            form.scanFilled += field.field.formField()
        }
        scanned = review
        val types = uiState.value.rows.map { it.type }
        val latest = review.treatmentsToSave
            .groupBy { it.kind }
            .mapValues { (_, treatments) -> treatments.maxOf { it.date!! } }
        lastDone.update { current ->
            current + latest.mapNotNull { (kind, date) ->
                types.firstOrNull { it.builtIn?.name == kind.name }?.let { it.id to LastDone(date, EventSource.SCAN) }
            }
        }
    }

    private fun PassportField.formField() = when (this) {
        PassportField.NAME -> ProfileField.NAME
        PassportField.BREED -> ProfileField.BREED
        PassportField.BIRTH_DATE -> ProfileField.BIRTH
        PassportField.CHIP -> ProfileField.CHIP
        PassportField.TATTOO -> ProfileField.TATTOO
    }

    fun next() {
        step.value = OnboardingStep.LAST_DONE
        phrase.value = null
    }

    fun back() {
        step.value = OnboardingStep.PROFILE
    }

    fun skip() {
        viewModelScope.launch { settingsRepository.setOnboardingDone() }
    }

    /** Set while saving, so a double tap on "Готово" doesn't save twice. */
    private var finishing = false

    fun finish() {
        if (finishing) return
        finishing = true
        viewModelScope.launch {
            val dog = dogRepository.observeDog().first()
            dogRepository.updateDog(
                dog.copy(
                    name = form.name.trim(),
                    breed = form.breed.trim().takeIf { it.isNotEmpty() },
                    birthDate = form.birthDate,
                    birthDayKnown = form.birthDate == null || form.birthDayKnown,
                    chipNumber = PetIdentifiers.normalizeChip(form.chipNumber),
                    tattooNumber = PetIdentifiers.normalizeTattoo(form.tattooNumber),
                )
            )
            form.weightGrams?.let { grams ->
                eventRepository.addWeight(grams, if (ProfileField.WEIGHT in form.voiceFilled) EventSource.VOICE else EventSource.TEXT)
            }
            val today = now().atZone(zone()).toLocalDate()
            // The passport's history of the procedures whose step-2 date is still the scanned one;
            // a date changed or cleared there means the user knows better.
            scanned?.let { review ->
                val types = uiState.value.rows.associate { it.type.id to it.type }
                val keptKinds = lastDone.value
                    .filterValues { it.source == EventSource.SCAN }
                    .keys.mapNotNull { types[it]?.builtIn?.name }
                    .toSet()
                val history = review.treatmentsToSave.filter { it.kind.name in keptKinds }
                if (history.isNotEmpty()) passportImports.import(review.copy(fields = emptyList(), treatments = history))
            }
            lastDone.value.filterValues { it.source != EventSource.SCAN }.forEach { (typeId, done) ->
                // A past day at noon; today keeps the current time.
                val at = if (done.date == today) now() else done.date.atTime(LocalTime.NOON).atZone(zone()).toInstant()
                eventRepository.markProcedureDone(typeId, done.source, at)
            }
            settingsRepository.setOnboardingDone()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                OnboardingViewModel(
                    container.dogRepository,
                    container.eventRepository,
                    container.recordRepository,
                    container.parserContextRepository,
                    container.settingsRepository,
                    container.passportImportRepository,
                    container.currentDate,
                    container.now,
                    container.zone,
                )
            }
        }
    }
}
