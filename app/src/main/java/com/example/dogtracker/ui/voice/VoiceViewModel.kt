package com.example.dogtracker.ui.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.SavedRecords
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParseResult
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.voice.AndroidVoiceInput
import com.example.dogtracker.voice.LanguageStatus
import com.example.dogtracker.voice.VoiceError
import com.example.dogtracker.voice.VoiceInput
import com.example.dogtracker.voice.VoiceMode
import com.example.dogtracker.voice.VoiceState
import com.example.dogtracker.voice.pickBestParse
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** What the voice sheet shows. [Hidden] means no sheet. */
sealed interface VoiceSheet {
    data object Hidden : VoiceSheet

    /** The explanation before the system dialog; [blocked] = "don't ask again", only settings can help. */
    data class Permission(val blocked: Boolean) : VoiceSheet

    /** The phone has no speech recognition: keyboard only. */
    data object Unavailable : VoiceSheet

    /** The offline language pack is missing; [started] once the system download was triggered. */
    data class LanguageDownload(val started: Boolean) : VoiceSheet

    data class Listening(
        val partial: String = "",
        val rmsDb: Float = 0f,
        val ready: Boolean = false,
        /** Speech ended, waiting for the final text. */
        val processing: Boolean = false,
    ) : VoiceSheet

    data class Failed(val error: VoiceError) : VoiceSheet

    data class Typing(val text: String = "") : VoiceSheet

    /** "Записать это?": several records, a plan, a new drug or a weight jump. */
    data class Confirm(val review: Review) : VoiceSheet

    /** "Не расслышал число": a weight without a number. [options] in grams, the last weight first if known. */
    data class ClarifyWeight(val review: Review, val options: List<Int>, val firstIsLast: Boolean) : VoiceSheet

    /** Nothing understood: offer to keep the phrase as a note. */
    data class ClarifyNothing(val phrase: String, val source: EventSource) : VoiceSheet
}

enum class MicPermission { GRANTED, ASK, BLOCKED }

/** Screens that want the raw phrase instead of records (voice onboarding). */
enum class CaptureMode { PROFILE, LAST_DONE }

/** A phrase captured for [mode]: all hypotheses, best first. */
data class CapturedPhrase(val mode: CaptureMode, val hypotheses: List<String>, val source: EventSource)

/**
 * One saved draft, for the "Записал: …" snackbar. [type] is null for weights and notes;
 * [nextDue] is the procedure's next date from the schedule after saving.
 */
data class SavedItem(val draft: Draft, val type: ProcedureType?, val isPlan: Boolean, val nextDue: LocalDate? = null)

data class SavedMessage(val records: SavedRecords, val items: List<SavedItem>, val today: LocalDate)

data class VoiceUiState(
    val sheet: VoiceSheet = VoiceSheet.Hidden,
    val mode: VoiceMode,
    val lang: Lang,
    val microphonePermissionAsked: Boolean = false,
    val procedureTypes: List<ProcedureType> = emptyList(),
    val saved: SavedMessage? = null,
)

/** Recognizer language for the app language. */
fun Lang.recognizerTag(): String = when (this) {
    Lang.RU -> "ru-RU"
    Lang.EN -> "en-US"
}

private const val MAX_WEIGHT_OPTIONS = 3

class VoiceViewModel(
    private val voiceInput: VoiceInput,
    private val parserContexts: ParserContextRepository,
    private val records: RecordRepository,
    private val scheduleRepository: ScheduleRepository,
    private val settingsRepository: SettingsRepository,
    /** Removes a reminder notification for a procedure just recorded. */
    private val cancelReminder: (procedureTypeId: Long) -> Unit,
) : ViewModel() {

    private val sheet = MutableStateFlow<VoiceSheet>(VoiceSheet.Hidden)
    private val lang = MutableStateFlow(Lang.RU)
    private val saved = MutableStateFlow<SavedMessage?>(null)

    val uiState: StateFlow<VoiceUiState> = combine(
        combine(sheet, lang, saved, ::Triple),
        settingsRepository.microphonePermissionAsked,
        records.observeProcedureTypes(),
    ) { (sheet, lang, saved), asked, types ->
        VoiceUiState(sheet, voiceInput.mode, lang, asked, types, saved)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VoiceUiState(mode = voiceInput.mode, lang = Lang.RU))

    private val _captures = MutableSharedFlow<CapturedPhrase>(extraBufferCapacity = 1)

    /** Phrases captured with [capture]; they never become records here. */
    val captures: SharedFlow<CapturedPhrase> = _captures

    /** While set, the next phrase goes to [captures] instead of being saved or reviewed. */
    private var captureMode: CaptureMode? = null

    /** Set once the language pack is known to be installed, so the check doesn't repeat. */
    private var languageReady = false
    private var job: Job? = null

    /** Drafts under review. While [correcting], the next phrase edits them instead of creating records. */
    private var review: Review? = null
    private var correcting = false

    init {
        viewModelScope.launch { voiceInput.state.collect(::onVoiceState) }
    }

    /** The app language; recognition and parsing follow it. */
    fun setLanguage(value: Lang) {
        if (lang.value != value) languageReady = false
        lang.value = value
    }

    // region Listening and typing

    fun onMicClick(permission: MicPermission) {
        sheet.value = when {
            voiceInput.mode == VoiceMode.UNAVAILABLE -> VoiceSheet.Unavailable
            permission == MicPermission.GRANTED -> return startListening()
            else -> VoiceSheet.Permission(blocked = permission == MicPermission.BLOCKED)
        }
    }

    /** The system permission dialog is about to be shown. */
    fun onPermissionRequested() {
        viewModelScope.launch { settingsRepository.setMicrophonePermissionAsked() }
    }

    fun onPermissionResult(granted: Boolean, blocked: Boolean) {
        if (granted) startListening() else sheet.value = VoiceSheet.Permission(blocked)
    }

    /** Back from system settings with the permission granted while the explanation is still open. */
    fun onPermissionGrantedInSettings() {
        if (sheet.value is VoiceSheet.Permission) startListening()
    }

    /** Stop recording and wait for the final text. */
    fun stop() = voiceInput.stop()

    /** Take what was heard so far without waiting for the recognizer to finish. */
    fun acceptPartial() {
        val partial = (sheet.value as? VoiceSheet.Listening)?.partial?.takeIf { it.isNotBlank() } ?: return
        voiceInput.cancel()
        parse(listOf(partial), EventSource.VOICE)
    }

    fun openKeyboard(text: String = "") {
        job?.cancel()
        voiceInput.cancel()
        sheet.value = VoiceSheet.Typing(text)
    }

    fun submitText(text: String) {
        if (text.isBlank()) return
        parse(listOf(text.trim()), EventSource.TEXT)
    }

    fun downloadLanguage() {
        voiceInput.downloadLanguage(lang.value.recognizerTag())
        sheet.value = VoiceSheet.LanguageDownload(started = true)
    }

    /**
     * Closes the current sheet. Backing out of a correction returns to the drafts under review;
     * otherwise the review is dropped without saving.
     */
    fun dismiss() {
        job?.cancel()
        voiceInput.cancel()
        val pending = review
        captureMode = null
        if (correcting && pending != null) {
            correcting = false
            sheet.value = reviewSheet(pending)
        } else {
            review = null
            correcting = false
            sheet.value = VoiceSheet.Hidden
        }
    }

    // endregion

    // region Review: ConfirmSheet and ClarifySheet

    /** Listens for one phrase and hands it to [captures] (onboarding fills its own fields). */
    fun capture(mode: CaptureMode, permission: MicPermission) {
        review = null
        correcting = false
        captureMode = mode
        onMicClick(permission)
    }

    /** "Исправить": the next phrase edits the drafts. Typed phrases are corrected by typing. */
    fun startCorrection(permission: MicPermission) {
        val current = review ?: return
        correcting = true
        if (current.source == EventSource.TEXT || voiceInput.mode == VoiceMode.UNAVAILABLE) {
            openKeyboard()
        } else {
            onMicClick(permission)
        }
    }

    fun toggleDraft(index: Int) = editReview { review ->
        review.copy(drafts = review.drafts.mapIndexed { i, item -> if (i == index) item.copy(selected = !item.selected) else item })
    }

    fun setDraftDate(index: Int, date: LocalDate?, time: LocalTime?) = editReview { review ->
        review.update(index) { DraftEdits.withDate(it, date, time, review.today) }
    }

    fun setDraftDrug(index: Int, drug: String?) = editReview { review ->
        review.update(index) { DraftEdits.withDrug(it, drug) }
    }

    fun setDraftNote(index: Int, note: String?) = editReview { review ->
        review.update(index) { DraftEdits.withNote(it, note) }
    }

    /** A weight picked or typed on the clarification sheet. */
    fun chooseWeight(grams: Int) {
        val current = review ?: return
        val index = current.drafts.indexOfFirst { DraftFlag.MISSING_VALUE in it.draft.flags }
        if (index < 0) return
        val updated = current.update(index) { DraftEdits.withWeight(it, grams, null, current.lastWeightGrams) }
        // The user just said what it is: a single record needs no second look.
        if (updated.drafts.size == 1) save(updated) else showReview(updated)
    }

    fun saveReview() {
        review?.let(::save)
    }

    fun saveAsNote() {
        val nothing = sheet.value as? VoiceSheet.ClarifyNothing ?: return
        viewModelScope.launch {
            val context = parserContexts.context(lang.value)
            val note = Draft(kind = DraftKind.NOTE, at = context.now.toLocalDateTime().withSecond(0).withNano(0), note = nothing.phrase)
            save(Review(nothing.phrase, listOf(ReviewDraft(note)), nothing.source, context.today, context.lastWeightGrams))
        }
    }

    fun undo(message: SavedMessage) {
        saved.update { if (it == message) null else it }
        viewModelScope.launch { records.undo(message.records) }
    }

    /** The snackbar timed out or was swiped away; the records stay. */
    fun undoDismissed(message: SavedMessage) {
        saved.update { if (it == message) null else it }
    }

    private fun editReview(transform: (Review) -> Review) {
        val current = review ?: return
        showReview(transform(current))
    }

    private fun showReview(value: Review) {
        review = value
        sheet.value = reviewSheet(value)
    }

    private fun reviewSheet(value: Review): VoiceSheet {
        val current = sheet.value
        val missing = value.drafts.any { DraftFlag.MISSING_VALUE in it.draft.flags }
        return when {
            !missing -> VoiceSheet.Confirm(value)
            // Keep the options computed when the clarification first opened.
            current is VoiceSheet.ClarifyWeight -> current.copy(review = value)
            else -> VoiceSheet.ClarifyWeight(value, listOfNotNull(value.lastWeightGrams), value.lastWeightGrams != null)
        }
    }

    // endregion

    private fun startListening() {
        job?.cancel()
        job = viewModelScope.launch {
            if (voiceInput.mode == VoiceMode.UNAVAILABLE) {
                sheet.value = VoiceSheet.Unavailable
                return@launch
            }
            val tag = lang.value.recognizerTag()
            if (!languageReady) {
                when (voiceInput.languageStatus(tag)) {
                    LanguageStatus.READY -> languageReady = true
                    LanguageStatus.DOWNLOADABLE -> {
                        sheet.value = VoiceSheet.LanguageDownload(started = false)
                        return@launch
                    }
                    LanguageStatus.DOWNLOADING -> {
                        sheet.value = VoiceSheet.LanguageDownload(started = true)
                        return@launch
                    }
                    // Older Android can't tell; errors from the recognizer cover a missing pack.
                    LanguageStatus.UNKNOWN -> Unit
                }
            }
            sheet.value = VoiceSheet.Listening()
            voiceInput.start(tag)
        }
    }

    private fun onVoiceState(state: VoiceState) {
        val current = sheet.value as? VoiceSheet.Listening ?: return
        when (state) {
            VoiceState.Idle -> Unit
            is VoiceState.Listening -> sheet.value = current.copy(
                partial = state.partial,
                rmsDb = state.rmsDb,
                ready = state.ready,
                processing = false,
            )
            is VoiceState.Processing -> sheet.value = current.copy(partial = state.partial, processing = true)
            is VoiceState.Result -> parse(state.hypotheses, EventSource.VOICE)
            is VoiceState.Error -> sheet.value = when (state.error) {
                VoiceError.PERMISSION -> VoiceSheet.Permission(blocked = false)
                else -> VoiceSheet.Failed(state.error)
            }
        }
    }

    private fun parse(texts: List<String>, source: EventSource) {
        captureMode?.let { mode ->
            captureMode = null
            sheet.value = VoiceSheet.Hidden
            _captures.tryEmit(CapturedPhrase(mode, texts, source))
            return
        }
        job?.cancel()
        job = viewModelScope.launch {
            val context = parserContexts.context(lang.value)
            val parses = texts.map { PhraseParser.parse(it, context) }
            val best = pickBestParse(parses)
            if (best == null) {
                sheet.value = VoiceSheet.Failed(VoiceError.NO_MATCH)
                return@launch
            }
            val pending = review
            if (correcting && pending != null) {
                correcting = false
                showReview(DraftEdits.applyCorrection(pending, parses[best]) ?: pending.copy(correctionMissed = true))
            } else {
                route(texts[best], parses[best], parses.filterIndexed { i, _ -> i != best }, source, context)
            }
        }
    }

    /** Handoff confidence routing: save right away, review, or ask. */
    private suspend fun route(
        phrase: String,
        result: ParseResult,
        alternatives: List<ParseResult>,
        source: EventSource,
        context: ParserContext,
    ) {
        if (result.drafts.isEmpty()) {
            review = null
            sheet.value = VoiceSheet.ClarifyNothing(phrase, source)
            return
        }
        val value = Review(phrase, result.drafts.map { ReviewDraft(it) }, source, context.today, context.lastWeightGrams)
        when {
            result.drafts.any { DraftFlag.MISSING_VALUE in it.flags } -> {
                review = value
                // The last weight first, then weights the other hypotheses heard.
                val heard = alternatives.flatMap { alt -> alt.drafts.mapNotNull { it.weightGrams } }
                val options = (listOfNotNull(context.lastWeightGrams) + heard).distinct().take(MAX_WEIGHT_OPTIONS)
                sheet.value = VoiceSheet.ClarifyWeight(value, options, firstIsLast = context.lastWeightGrams != null)
            }
            result.confidence == Confidence.HIGH -> save(value)
            else -> showReview(value)
        }
    }

    private fun save(value: Review) {
        job?.cancel()
        job = viewModelScope.launch {
            val drafts = value.selectedDrafts
            val types = records.observeProcedureTypes().first()
            val result = records.save(drafts, value.source)
            // Only what was actually saved (see RecordRepository.save) goes into the message.
            val items = drafts.mapNotNull { draft ->
                val type = draft.procedure?.let { RecordRepository.resolve(it, types) }
                when {
                    draft.kind == DraftKind.PROCEDURE && type == null -> null
                    draft.kind == DraftKind.WEIGHT && draft.weightGrams == null -> null
                    draft.kind == DraftKind.PROFILE -> null
                    else -> SavedItem(draft, type, isPlan = type != null && draft.at.toLocalDate().isAfter(value.today))
                }
            }
            items.filter { it.type != null && !it.isPlan }.forEach { cancelReminder(it.type!!.id) }
            // A later record of the same type may already exist, so ask the schedule rather than add the interval.
            val due = scheduleRepository.currentDueItems().associate { it.procedureType.id to it.dueDate }
            val withNext = items.map { item -> item.type?.let { item.copy(nextDue = due[it.id]) } ?: item }
            review = null
            correcting = false
            sheet.value = VoiceSheet.Hidden
            saved.value = SavedMessage(result, withNext, value.today)
        }
    }

    override fun onCleared() {
        voiceInput.destroy()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = this[APPLICATION_KEY] as DogTrackerApplication
                val container = application.container
                VoiceViewModel(
                    AndroidVoiceInput(application),
                    container.parserContextRepository,
                    container.recordRepository,
                    container.scheduleRepository,
                    container.settingsRepository,
                    container.reminderNotifier::cancel,
                )
            }
        }
    }
}
