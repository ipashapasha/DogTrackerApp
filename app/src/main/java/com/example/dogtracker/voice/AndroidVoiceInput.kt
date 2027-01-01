package com.example.dogtracker.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * [VoiceInput] over the system SpeechRecognizer: on-device on Android 12+ when available,
 * otherwise the regular recognizer with EXTRA_PREFER_OFFLINE. Never the system Google dialog.
 */
class AndroidVoiceInput(private val context: Context) : VoiceInput {

    override val mode: VoiceMode by lazy {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> VoiceMode.ON_DEVICE
            SpeechRecognizer.isRecognitionAvailable(context) -> VoiceMode.PREFER_OFFLINE
            else -> VoiceMode.UNAVAILABLE
        }
    }

    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    override val state: StateFlow<VoiceState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null

    private fun recognizer(): SpeechRecognizer = recognizer ?: when {
        mode == VoiceMode.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else -> SpeechRecognizer.createSpeechRecognizer(context)
    }.also {
        it.setRecognitionListener(listener)
        recognizer = it
    }

    override suspend fun languageStatus(languageTag: String): LanguageStatus =
        if (mode == VoiceMode.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSupport(languageTag)
        } else {
            LanguageStatus.UNKNOWN
        }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkSupport(languageTag: String): LanguageStatus = suspendCancellableCoroutine { cont ->
        val language = Locale.forLanguageTag(languageTag).language
        fun List<String>.hasLanguage() = any { Locale.forLanguageTag(it).language == language }
        recognizer().checkRecognitionSupport(
            recognizerIntent(languageTag),
            context.mainExecutor,
            object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    val status = when {
                        support.installedOnDeviceLanguages.hasLanguage() -> LanguageStatus.READY
                        support.pendingOnDeviceLanguages.hasLanguage() -> LanguageStatus.DOWNLOADING
                        support.supportedOnDeviceLanguages.hasLanguage() -> LanguageStatus.DOWNLOADABLE
                        else -> LanguageStatus.UNKNOWN
                    }
                    if (cont.isActive) cont.resume(status)
                }

                override fun onError(error: Int) {
                    if (cont.isActive) cont.resume(LanguageStatus.UNKNOWN)
                }
            },
        )
    }

    override fun downloadLanguage(languageTag: String) {
        if (mode == VoiceMode.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            recognizer().triggerModelDownload(recognizerIntent(languageTag))
        }
    }

    override fun start(languageTag: String) {
        _state.value = VoiceState.Listening()
        recognizer().startListening(recognizerIntent(languageTag))
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        _state.value = VoiceState.Idle
        recognizer?.cancel()
    }

    override fun destroy() {
        _state.value = VoiceState.Idle
        recognizer?.destroy()
        recognizer = null
    }

    private fun recognizerIntent(languageTag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // A hint only: many recognizers use their own end-of-speech detection.
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MILLIS)
        .apply { if (mode == VoiceMode.PREFER_OFFLINE) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true) }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = updateListening { it.copy(ready = true) }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = updateListening { it.copy(rmsDb = rmsdB) }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = _state.update { current ->
            if (current is VoiceState.Listening) VoiceState.Processing(current.partial) else current
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults.hypotheses().firstOrNull()?.takeIf { it.isNotBlank() } ?: return
            _state.update { current ->
                when (current) {
                    is VoiceState.Listening -> current.copy(partial = text)
                    is VoiceState.Processing -> current.copy(partial = text)
                    else -> current
                }
            }
        }

        override fun onResults(results: Bundle?) {
            if (!isActive()) return
            val hypotheses = results.hypotheses().filter { it.isNotBlank() }
            val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.toList().orEmpty()
            _state.value = if (hypotheses.isEmpty()) {
                VoiceState.Error(VoiceError.NO_MATCH)
            } else {
                VoiceState.Result(hypotheses, confidences)
            }
        }

        override fun onError(error: Int) {
            // Late errors after cancel() or after a result are noise (e.g. ERROR_CLIENT).
            if (!isActive()) return
            _state.value = VoiceState.Error(errorKind(error))
            // A recognizer that failed can stay stuck; the next start gets a fresh one.
            recognizer?.destroy()
            recognizer = null
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun isActive() = _state.value.let { it is VoiceState.Listening || it is VoiceState.Processing }

    private fun updateListening(transform: (VoiceState.Listening) -> VoiceState.Listening) = _state.update { current ->
        if (current is VoiceState.Listening) transform(current) else current
    }

    private fun Bundle?.hypotheses(): List<String> =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()

    private companion object {
        const val MAX_RESULTS = 3
        const val SILENCE_MILLIS = 1_500L

        fun errorKind(error: Int): VoiceError = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceError.NO_MATCH
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceError.OFFLINE_UNAVAILABLE
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceError.PERMISSION
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> VoiceError.BUSY
            else -> VoiceError.OTHER
        }
    }
}
