package com.example.dogtracker.testing

import com.example.dogtracker.voice.LanguageStatus
import com.example.dogtracker.voice.VoiceInput
import com.example.dogtracker.voice.VoiceMode
import com.example.dogtracker.voice.VoiceState
import kotlinx.coroutines.flow.MutableStateFlow

/** Records calls; tests drive recognition by setting [state]. */
class FakeVoiceInput(
    override val mode: VoiceMode = VoiceMode.ON_DEVICE,
    var languageStatus: LanguageStatus = LanguageStatus.READY,
) : VoiceInput {
    override val state = MutableStateFlow<VoiceState>(VoiceState.Idle)

    val started = mutableListOf<String>()
    val downloads = mutableListOf<String>()
    var languageChecks = 0
    var stopped = 0
    var destroyed = false

    override suspend fun languageStatus(languageTag: String): LanguageStatus {
        languageChecks++
        return languageStatus
    }

    override fun downloadLanguage(languageTag: String) {
        downloads += languageTag
    }

    override fun start(languageTag: String) {
        started += languageTag
        state.value = VoiceState.Listening()
    }

    override fun stop() {
        stopped++
    }

    override fun cancel() {
        state.value = VoiceState.Idle
    }

    override fun destroy() {
        destroyed = true
    }
}
