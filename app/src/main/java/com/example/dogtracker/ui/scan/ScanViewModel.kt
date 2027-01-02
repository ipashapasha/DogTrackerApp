package com.example.dogtracker.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.BuildConfig
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.repo.PassportImport
import com.example.dogtracker.data.repo.PassportImportRepository
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.domain.passport.PassportReview
import com.example.dogtracker.domain.passport.PassportReviewEdits
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.PageText
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.PassportMerge
import com.example.dogtracker.parser.passport.PassportParser
import com.example.dogtracker.scan.AiDownload
import com.example.dogtracker.scan.AiStatus
import com.example.dogtracker.scan.HandwritingReader
import com.example.dogtracker.scan.PageRecognizer
import com.example.dogtracker.scan.PageSource
import com.example.dogtracker.scan.PageStore
import com.example.dogtracker.scan.ScanPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/** Where the scan was opened from; from onboarding, the result fills its form (see [ScanViewModel.handOffs]). */
enum class ScanOrigin { PET, ONBOARDING }

/** A one-time message on the scan screen. */
enum class ScanMessage { SAVE_FAILED, TOO_MANY_PAGES, CAMERA_FAILED, RECOGNITION_FAILED, IMPORT_FAILED }

sealed interface ScanPhase {
    /** Taking pages. */
    data object Pages : ScanPhase

    data class Recognizing(val done: Int, val total: Int) : ScanPhase

    /** The on-device model reads the handwriting after text recognition; can be skipped. */
    data class ReadingHandwriting(val done: Int, val total: Int) : ScanPhase

    /**
     * What the pages gave, for the user to check and correct before saving. [unreadablePages]
     * (indices) gave almost no text: likely blurred, glaring or too far away.
     */
    data class Review(
        val review: PassportReview,
        val saving: Boolean = false,
        val unreadablePages: List<Int> = emptyList(),
        /** The handwriting was read by the on-device model too. */
        val handwritingRead: Boolean = false,
        /** The model could read the handwriting once downloaded, or is being downloaded. */
        val aiOffer: AiOffer? = null,
    ) : ScanPhase
}

/** Offering the on-device model for handwriting, when the phone supports it but doesn't have it yet. */
sealed interface AiOffer {
    data object Downloadable : AiOffer

    /** [fraction] is null while the size isn't known. */
    data class Downloading(val fraction: Float?) : AiOffer

    /** Downloaded: recognizing again reads the handwriting. */
    data object Ready : AiOffer

    data object Failed : AiOffer
}

/** "Добавлено из паспорта…" with an undo, shown after the scan closed. */
data class PassportImportMessage(val import: PassportImport, val records: Int)

data class ScanUiState(
    /** Null while no scan is open. */
    val origin: ScanOrigin? = null,
    val pages: List<ScanPage> = emptyList(),
    /** The page the next shot replaces ("Переснять"), by index. */
    val retaking: Int? = null,
    /** A shot or picked photos are being stored; the shutter waits. */
    val saving: Boolean = false,
    val message: ScanMessage? = null,
    val cameraPermissionAsked: Boolean = false,
    val phase: ScanPhase = ScanPhase.Pages,
) {
    val isOpen get() = origin != null
}

/**
 * One passport scan: pages photographed or picked, retaken, deleted, then recognized.
 * Lives at the activity level so the session survives rotation; the pages are cache files
 * removed when the scan closes.
 */
class ScanViewModel(
    private val pageStore: PageStore,
    private val settingsRepository: SettingsRepository,
    private val recognizer: PageRecognizer,
    private val today: () -> LocalDate,
    private val imports: PassportImportRepository,
    private val handwriting: HandwritingReader,
    /** Debug builds keep a copy of what was recognized, for building parser test fixtures. */
    private val onRecognized: suspend (List<PageText>) -> Unit = {},
) : ViewModel() {
    private val session = MutableStateFlow(ScanUiState())
    private var recognition: Job? = null
    private var aiDownload: Job? = null
    /** "Пропустить" during the handwriting step, and the model call it stops. */
    private var skipHandwriting = false
    private var currentRead: Job? = null
    /** Days already recorded per procedure, for telling duplicates while the review is edited. */
    private var recorded: Map<ProcedureKind, Set<LocalDate>> = emptyMap()

    private val _importMessage = MutableStateFlow<PassportImportMessage?>(null)
    val importMessage: StateFlow<PassportImportMessage?> = _importMessage

    /** A review checked during onboarding: it fills the onboarding form instead of being saved here. */
    private val _handOffs = Channel<PassportReview>(Channel.BUFFERED)
    val handOffs: Flow<PassportReview> = _handOffs.receiveAsFlow()

    val uiState: StateFlow<ScanUiState> =
        combine(session, settingsRepository.cameraPermissionAsked) { state, asked -> state.copy(cameraPermissionAsked = asked) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ScanUiState())

    init {
        // A scan the process didn't live to close leaves files behind.
        viewModelScope.launch { pageStore.clear() }
    }

    fun open(origin: ScanOrigin) {
        if (session.value.isOpen) return
        session.value = ScanUiState(origin = origin)
    }

    /** Where the camera should write the next shot. */
    fun newShotFile(): File = pageStore.newShotFile()

    fun onShot(path: String) = store(listOf(PageSource.Shot(path)))

    fun onPicked(uris: List<String>) {
        val room = MAX_PAGES - session.value.pages.size + if (session.value.retaking != null) 1 else 0
        if (uris.size > room) session.update { it.copy(message = ScanMessage.TOO_MANY_PAGES) }
        store(uris.take(room).map { PageSource.Picked(it) })
    }

    fun onCameraFailed() = session.update { it.copy(message = ScanMessage.CAMERA_FAILED) }

    fun retake(index: Int) = session.update { if (index in it.pages.indices) it.copy(retaking = index) else it }

    fun cancelRetake() = session.update { it.copy(retaking = null) }

    fun delete(index: Int) {
        val page = session.value.pages.getOrNull(index) ?: return
        session.update { state ->
            state.copy(
                pages = state.pages - page,
                retaking = state.retaking?.let { r -> if (r == index) null else if (r > index) r - 1 else r },
            )
        }
        viewModelScope.launch { pageStore.delete(page) }
    }

    /**
     * Reads every page in order and parses them, with breed names in [lang]. A page that fails is
     * left empty; if all fail, the scan says so.
     */
    fun recognize(lang: Lang) {
        val pages = session.value.pages
        if (pages.isEmpty() || recognition?.isActive == true) return
        session.update { it.copy(phase = ScanPhase.Recognizing(0, pages.size), retaking = null) }
        recognition = viewModelScope.launch {
            var failures = 0
            val results = pages.mapIndexed { index, page ->
                val text = try {
                    recognizer.recognize(page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                    PageText(0, 0, emptyList())
                }
                session.update { it.copy(phase = ScanPhase.Recognizing(index + 1, pages.size)) }
                text
            }
            if (failures == pages.size) {
                session.update { it.copy(phase = ScanPhase.Pages, message = ScanMessage.RECOGNITION_FAILED) }
            } else {
                onRecognized(results)
                // A few dozen lines: quick enough for the main thread.
                var draft = PassportParser.parse(results, today(), lang)
                val status = handwriting.status()
                val ai = if (status == AiStatus.AVAILABLE) readHandwriting(pages) else null
                ai?.let { draft = PassportMerge.merge(draft, it) }
                recorded = imports.recorded()
                val unreadable = results.indices.filter { results[it].lines.size < MIN_READABLE_LINES }
                val offer = when (status) {
                    AiStatus.DOWNLOADABLE -> AiOffer.Downloadable
                    AiStatus.DOWNLOADING -> AiOffer.Downloading(null)
                    else -> null
                }
                session.update {
                    it.copy(phase = ScanPhase.Review(imports.review(draft, today()), unreadablePages = unreadable, handwritingRead = ai != null, aiOffer = offer))
                }
            }
        }
    }

    /**
     * Each page through the on-device model, in order. Returns what it read, combined; null when
     * it read nothing or was skipped before reading anything.
     */
    private suspend fun readHandwriting(pages: List<ScanPage>): PassportDraft? {
        skipHandwriting = false
        val read = mutableListOf<PassportDraft>()
        for ((index, page) in pages.withIndex()) {
            if (skipHandwriting) break
            session.update { it.copy(phase = ScanPhase.ReadingHandwriting(index, pages.size)) }
            val result = coroutineScope {
                val call = async { handwriting.read(page, index, today()) }
                currentRead = call
                try {
                    call.await()
                } catch (e: CancellationException) {
                    // "Пропустить" cancels just this call; anything else cancels the scan.
                    if (skipHandwriting) null else throw e
                }
            }
            result?.let { read += it }
        }
        return read.takeIf { it.isNotEmpty() }?.let(PassportMerge::combinePages)
    }

    /** Stops the handwriting step: the review uses text recognition alone (plus pages already read). */
    fun skipHandwriting() {
        skipHandwriting = true
        currentRead?.cancel()
    }

    /** Asks the system to download the model, on the user's request from the review. */
    fun downloadModel() {
        if (aiDownload?.isActive == true) return
        setOffer(AiOffer.Downloading(null))
        aiDownload = viewModelScope.launch {
            handwriting.download().collect { step ->
                setOffer(
                    when (step) {
                        is AiDownload.Progress -> AiOffer.Downloading(step.fraction)
                        AiDownload.Done -> AiOffer.Ready
                        AiDownload.Failed -> AiOffer.Failed
                    },
                )
            }
        }
    }

    private fun setOffer(offer: AiOffer) = session.update { state ->
        val phase = state.phase as? ScanPhase.Review ?: return@update state
        state.copy(phase = phase.copy(aiOffer = offer))
    }

    fun cancelRecognition() {
        skipHandwriting = false
        currentRead?.cancel()
        recognition?.cancel()
        session.update { it.copy(phase = ScanPhase.Pages) }
    }

    /** From the review back to the pages, to add or retake some; recognizing again rebuilds the review. */
    fun backToPages() = session.update { it.copy(phase = ScanPhase.Pages) }

    fun toggleField(field: PassportField) = editReview { PassportReviewEdits.toggleField(it, field) }

    fun editField(field: PassportField, value: String) = editReview { PassportReviewEdits.editField(it, field, value) }

    fun toggleTreatment(id: Int) = editReview { PassportReviewEdits.toggleTreatment(it, id) }

    fun editTreatment(id: Int, kind: ProcedureKind, drug: String, date: LocalDate?) =
        editReview { PassportReviewEdits.editTreatment(it, id, kind, drug, date, recorded) }

    /**
     * Saves what's checked in one go and closes the scan; the app offers an undo. Opened from
     * onboarding, the review goes to its form instead and is saved with the profile there.
     */
    fun saveReview() {
        val phase = session.value.phase as? ScanPhase.Review ?: return
        if (phase.saving || !phase.review.canSave) return
        if (session.value.origin == ScanOrigin.ONBOARDING) {
            _handOffs.trySend(phase.review)
            close()
            return
        }
        session.update { it.copy(phase = phase.copy(saving = true)) }
        viewModelScope.launch {
            try {
                val result = imports.import(phase.review)
                _importMessage.value = PassportImportMessage(result, result.eventIds.size)
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.update { it.copy(phase = phase.copy(saving = false), message = ScanMessage.IMPORT_FAILED) }
            }
        }
    }

    fun undoImport(message: PassportImportMessage) {
        _importMessage.update { if (it == message) null else it }
        viewModelScope.launch { imports.undo(message.import) }
    }

    /** The snackbar timed out or was swiped away; the import stays. */
    fun importMessageDismissed(message: PassportImportMessage) = _importMessage.update { if (it == message) null else it }

    private fun editReview(change: (PassportReview) -> PassportReview) = session.update { state ->
        val phase = state.phase as? ScanPhase.Review ?: return@update state
        if (phase.saving) state else state.copy(phase = phase.copy(review = change(phase.review)))
    }

    fun messageShown() = session.update { it.copy(message = null) }

    fun onCameraPermissionAsked() {
        viewModelScope.launch { settingsRepository.setCameraPermissionAsked() }
    }

    /** Ends the scan and deletes its pages. */
    fun close() {
        recognition?.cancel()
        session.value = ScanUiState()
        viewModelScope.launch { pageStore.clear() }
        releaseRecognition()
    }

    override fun onCleared() = releaseRecognition()

    /** ML Kit's models and the on-device model's connection aren't needed until the next scan. */
    private fun releaseRecognition() {
        recognizer.release()
        handwriting.release()
    }

    /** Stores [sources] in order; the first replaces the page being retaken, the rest are added. */
    private fun store(sources: List<PageSource>) {
        if (sources.isEmpty()) return
        session.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                for (source in sources) {
                    val page = try {
                        pageStore.save(source)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        session.update { it.copy(message = ScanMessage.SAVE_FAILED) }
                        continue
                    }
                    var replaced: ScanPage? = null
                    session.update { state ->
                        val retaking = state.retaking
                        if (!state.isOpen) return@update state
                        if (retaking != null && retaking in state.pages.indices) {
                            replaced = state.pages[retaking]
                            state.copy(pages = state.pages.toMutableList().also { it[retaking] = page }, retaking = null)
                        } else {
                            state.copy(pages = state.pages + page)
                        }
                    }
                    // Closed while saving: the page is an orphan.
                    if (!session.value.isOpen) pageStore.delete(page)
                    replaced?.let { pageStore.delete(it) }
                }
            } finally {
                session.update { it.copy(saving = false) }
            }
        }
    }

    companion object {
        /** A passport has fewer pages worth scanning; this keeps memory and recognition time in check. */
        const val MAX_PAGES = 20

        /** A passport page has a title and labels at least; fewer lines means it wasn't really read. */
        const val MIN_READABLE_LINES = 3

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                ScanViewModel(
                    container.pageStore,
                    container.settingsRepository,
                    container.pageRecognizer,
                    today = { container.now().atZone(container.zone()).toLocalDate() },
                    imports = container.passportImportRepository,
                    handwriting = container.handwritingReader,
                    onRecognized = { pages -> if (BuildConfig.DEBUG) container.ocrDumps.save(pages) },
                )
            }
        }
    }
}
