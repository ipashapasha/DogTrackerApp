package com.example.dogtracker.ui.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParseResult
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.voice.AndroidVoiceInput
import com.example.dogtracker.voice.LanguageStatus
import com.example.dogtracker.voice.VoiceError
import com.example.dogtracker.voice.VoiceInput
import com.example.dogtracker.voice.VoiceMode
import com.example.dogtracker.voice.VoiceState
import com.example.dogtracker.voice.pickBestParse
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    /** What the parser made of the phrase. Step 7 replaces this with saving / review / clarification. */
    data class Understood(
        val phrase: String,
        val result: ParseResult,
        /** Other recognizer hypotheses, for the clarification screen. */
        val alternatives: List<String>,
        val source: EventSource,
    ) : VoiceSheet
}

enum class MicPermission { GRANTED, ASK, BLOCKED }

data class VoiceUiState(
    val sheet: VoiceSheet = VoiceSheet.Hidden,
    val mode: VoiceMode,
    val lang: Lang,
    val microphonePermissionAsked: Boolean = false,
)

/** Recognizer language for the app language. */
fun Lang.recognizerTag(): String = when (this) {
    Lang.RU -> "ru-RU"
    Lang.EN -> "en-US"
}

class VoiceViewModel(
    private val voiceInput: VoiceInput,
    private val parserContexts: ParserContextRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val sheet = MutableStateFlow<VoiceSheet>(VoiceSheet.Hidden)
    private val lang = MutableStateFlow(Lang.RU)

    val uiState: StateFlow<VoiceUiState> = combine(
        sheet,
        lang,
        settingsRepository.microphonePermissionAsked,
    ) { sheet, lang, asked ->
        VoiceUiState(sheet, voiceInput.mode, lang, asked)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VoiceUiState(mode = voiceInput.mode, lang = Lang.RU))

    /** Set once the language pack is known to be installed, so the check doesn't repeat. */
    private var languageReady = false
    private var job: Job? = null

    init {
        viewModelScope.launch { voiceInput.state.collect(::onVoiceState) }
    }

    /** The app language; recognition and parsing follow it. */
    fun setLanguage(value: Lang) {
        if (lang.value != value) languageReady = false
        lang.value = value
    }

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

    fun dismiss() {
        job?.cancel()
        voiceInput.cancel()
        sheet.value = VoiceSheet.Hidden
    }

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
        job?.cancel()
        job = viewModelScope.launch {
            val context = parserContexts.context(lang.value)
            val best = pickBestParse(texts) { PhraseParser.parse(it, context) }
            sheet.value = if (best == null) {
                VoiceSheet.Failed(VoiceError.NO_MATCH)
            } else {
                VoiceSheet.Understood(
                    phrase = texts[best.index],
                    result = best.result,
                    alternatives = texts.filterIndexed { index, _ -> index != best.index },
                    source = source,
                )
            }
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
                    container.settingsRepository,
                )
            }
        }
    }
}
