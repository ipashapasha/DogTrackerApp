package com.example.dogtracker.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.voice.VoiceError
import com.example.dogtracker.voice.VoiceMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceSheetContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val events = mutableListOf<String>()
    private val actions = VoiceSheetActions(
        onAllowMicrophone = { events += "allow" },
        onOpenAppSettings = { events += "settings" },
        onRetry = { events += "retry" },
        onKeyboard = { events += "keyboard" },
        onSubmitText = { events += "submit $it" },
        onDownloadLanguage = { events += "download" },
    )
    private var state by mutableStateOf(VoiceUiState(mode = VoiceMode.ON_DEVICE, lang = Lang.EN))

    private fun show(sheet: VoiceSheet, mode: VoiceMode = VoiceMode.ON_DEVICE) {
        state = state.copy(sheet = sheet, mode = mode)
        rule.setContent { DogTrackerTheme { VoiceSheetContent(state, actions, animate = false) } }
    }

    private fun tap(text: Int) = rule.onNodeWithText(context.getString(text)).performClick()

    @Test
    fun theMicrophoneIsAskedForOrSentToSettingsWhenBlocked() {
        show(VoiceSheet.Permission(blocked = false))
        tap(R.string.voice_permission_allow)
        tap(R.string.voice_keyboard)

        state = state.copy(sheet = VoiceSheet.Permission(blocked = true))
        rule.waitForIdle()
        tap(R.string.voice_permission_settings)

        assertEquals(listOf("allow", "keyboard", "settings"), events)
    }

    @Test
    fun aMissingLanguageIsOfferedForDownloadWithTheKeyboardMeanwhile() {
        show(VoiceSheet.LanguageDownload(started = false))
        tap(R.string.voice_download_action)

        state = state.copy(sheet = VoiceSheet.LanguageDownload(started = true))
        rule.waitForIdle()
        tap(R.string.voice_keyboard)
        tap(R.string.voice_again)

        assertEquals(listOf("download", "keyboard", "retry"), events)
    }

    @Test
    fun typedTextIsSubmittedAndSpeakingIsOfferedOnlyWithARecognizer() {
        show(VoiceSheet.Typing())
        rule.onNodeWithText(context.getString(R.string.voice_typing_placeholder)).performTextInput("bath today")
        tap(R.string.voice_done)
        rule.onNodeWithText(context.getString(R.string.voice_speak)).assertExists()

        state = state.copy(mode = VoiceMode.UNAVAILABLE)
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.voice_speak)).assertDoesNotExist()

        assertEquals(listOf("submit bath today"), events)
    }

    @Test
    fun nothingHeardOffersToTryAgainOrType() {
        show(VoiceSheet.Failed(VoiceError.NO_MATCH))
        rule.onNodeWithText(context.getString(R.string.voice_error_no_match_title)).assertExists()
        tap(R.string.voice_again)
        tap(R.string.voice_keyboard)

        assertEquals(listOf("retry", "keyboard"), events)
    }
}
