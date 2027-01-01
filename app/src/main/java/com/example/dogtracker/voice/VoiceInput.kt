package com.example.dogtracker.voice

import kotlinx.coroutines.flow.StateFlow

/** Which recognizer the phone offers. */
enum class VoiceMode {
    /** Android 12+ on-device recognizer: audio never leaves the phone. */
    ON_DEVICE,

    /** The regular system recognizer asked to prefer offline models (Android 11, or no on-device one). */
    PREFER_OFFLINE,

    /** No recognition service at all: keyboard only. */
    UNAVAILABLE,
}

enum class VoiceError {
    /** Nothing was heard or nothing matched. */
    NO_MATCH,

    /** The language pack isn't on the phone and the recognizer can't go online. */
    OFFLINE_UNAVAILABLE,

    /** RECORD_AUDIO was revoked while listening. */
    PERMISSION,

    /** Another app holds the recognizer. */
    BUSY,
    OTHER,
}

/** Whether the on-device model for a language is on the phone (Android 13+ can tell). */
enum class LanguageStatus { READY, DOWNLOADABLE, DOWNLOADING, UNKNOWN }

sealed interface VoiceState {
    data object Idle : VoiceState

    /** [ready] turns true once the microphone is open; [rmsDb] drives the wave. */
    data class Listening(
        val partial: String = "",
        val rmsDb: Float = 0f,
        val ready: Boolean = false,
    ) : VoiceState

    /** Speech ended; waiting for the final hypotheses. */
    data class Processing(val partial: String) : VoiceState

    /** Up to 3 hypotheses, best first; [confidences] may be empty when the recognizer doesn't give them. */
    data class Result(val hypotheses: List<String>, val confidences: List<Float>) : VoiceState

    data class Error(val error: VoiceError) : VoiceState
}

/**
 * Speech to text. Android's SpeechRecognizer stands behind it in the MVP; the interface leaves room
 * for another engine (e.g. Vosk) later. All calls must be made on the main thread.
 */
interface VoiceInput {
    val mode: VoiceMode
    val state: StateFlow<VoiceState>

    suspend fun languageStatus(languageTag: String): LanguageStatus

    /** Asks the system to download the on-device model; the system shows its own progress. */
    fun downloadLanguage(languageTag: String)

    fun start(languageTag: String)

    /** Stops recording; the final result follows. */
    fun stop()

    /** Stops without a result and returns to [VoiceState.Idle]. */
    fun cancel()

    fun destroy()
}
