package com.example.dogtracker.ui.voice

import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.testing.FakeDaos
import com.example.dogtracker.testing.FakeSettingsRepository
import com.example.dogtracker.testing.FakeVoiceInput
import com.example.dogtracker.voice.LanguageStatus
import com.example.dogtracker.voice.VoiceError
import com.example.dogtracker.voice.VoiceMode
import com.example.dogtracker.voice.VoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceViewModelTest {
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val daos = FakeDaos()
    private val settings = FakeSettingsRepository()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(voice: FakeVoiceInput = FakeVoiceInput()): VoiceViewModel {
        val dogs = DogRepository(daos.dogDao)
        val contexts = ParserContextRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC })
        return VoiceViewModel(voice, contexts, settings)
    }

    private fun VoiceViewModel.sheet() = uiState.value.sheet

    @Test
    fun `granted microphone starts listening in the app language`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.setLanguage(Lang.EN)

        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        assertEquals(listOf("en-US"), voice.started)
        assertTrue(vm.sheet() is VoiceSheet.Listening)
    }

    @Test
    fun `partial text and level are shown while listening`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        voice.state.value = VoiceState.Listening(partial = "дал таблетку", rmsDb = 5f, ready = true)
        advanceUntilIdle()
        assertEquals(VoiceSheet.Listening("дал таблетку", 5f, ready = true), vm.sheet())

        voice.state.value = VoiceState.Processing("дал таблетку от клещей")
        advanceUntilIdle()
        assertEquals(VoiceSheet.Listening("дал таблетку от клещей", 5f, ready = true, processing = true), vm.sheet())
    }

    @Test
    fun `final hypotheses are parsed and the best one is picked`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        voice.state.value = VoiceState.Result(listOf("вес кило", "вес 18 и 6"), emptyList())
        advanceUntilIdle()

        val sheet = vm.sheet() as VoiceSheet.Understood
        assertEquals("вес 18 и 6", sheet.phrase)
        assertEquals(listOf("вес кило"), sheet.alternatives)
        assertEquals(EventSource.VOICE, sheet.source)
        assertEquals(18_600, sheet.result.drafts.single().weightGrams)
    }

    @Test
    fun `the parser gets the last weight and known drugs from the database`() = runTest {
        daos.events.value = listOf(
            Event(id = 1, dogId = 1, kind = EventKind.WEIGHT, at = now, weightGrams = 18_400, source = EventSource.TAP, createdAt = now),
            Event(id = 2, dogId = 1, kind = EventKind.PROCEDURE, at = now, drug = "Мильбемакс", source = EventSource.VOICE, createdAt = now),
        )
        val vm = viewModel()

        vm.submitText("вес 21 кг")
        advanceUntilIdle()
        val weight = (vm.sheet() as VoiceSheet.Understood).result.drafts.single()
        assertTrue(DraftFlag.WEIGHT_JUMP in weight.flags)

        vm.submitText("дал мильбемакс от глистов")
        advanceUntilIdle()
        val deworm = vm.sheet() as VoiceSheet.Understood
        assertEquals(Confidence.HIGH, deworm.result.confidence)
        assertEquals(EventSource.TEXT, deworm.source)
    }

    @Test
    fun `accepting the partial text skips the final result`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()
        voice.state.value = VoiceState.Listening(partial = "подстриг когти", ready = true)
        advanceUntilIdle()

        vm.acceptPartial()
        advanceUntilIdle()

        assertEquals(VoiceState.Idle, voice.state.value)
        assertEquals(DraftKind.PROCEDURE, (vm.sheet() as VoiceSheet.Understood).result.drafts.single().kind)
    }

    @Test
    fun `permission explanation comes before the system dialog`() = runTest {
        val vm = viewModel()

        vm.onMicClick(MicPermission.ASK)
        advanceUntilIdle()
        assertEquals(VoiceSheet.Permission(blocked = false), vm.sheet())

        vm.onPermissionRequested()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.microphonePermissionAsked)

        vm.onPermissionResult(granted = false, blocked = true)
        advanceUntilIdle()
        assertEquals(VoiceSheet.Permission(blocked = true), vm.sheet())

        vm.onMicClick(MicPermission.BLOCKED)
        advanceUntilIdle()
        assertEquals(VoiceSheet.Permission(blocked = true), vm.sheet())
    }

    @Test
    fun `granting the permission starts listening`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.ASK)

        vm.onPermissionResult(granted = true, blocked = false)
        advanceUntilIdle()

        assertEquals(1, voice.started.size)
    }

    @Test
    fun `missing language pack offers a download`() = runTest {
        val voice = FakeVoiceInput(languageStatus = LanguageStatus.DOWNLOADABLE)
        val vm = viewModel(voice)

        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()
        assertEquals(VoiceSheet.LanguageDownload(started = false), vm.sheet())
        assertTrue(voice.started.isEmpty())

        vm.downloadLanguage()
        advanceUntilIdle()
        assertEquals(listOf("ru-RU"), voice.downloads)
        assertEquals(VoiceSheet.LanguageDownload(started = true), vm.sheet())
    }

    @Test
    fun `installed language is checked only once`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)

        repeat(2) {
            vm.onMicClick(MicPermission.GRANTED)
            advanceUntilIdle()
            vm.dismiss()
        }

        assertEquals(1, voice.languageChecks)
        assertEquals(2, voice.started.size)
    }

    @Test
    fun `recognizer errors are shown`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        voice.state.value = VoiceState.Error(VoiceError.NO_MATCH)
        advanceUntilIdle()

        assertEquals(VoiceSheet.Failed(VoiceError.NO_MATCH), vm.sheet())
    }

    @Test
    fun `no recognizer means keyboard only`() = runTest {
        val vm = viewModel(FakeVoiceInput(mode = VoiceMode.UNAVAILABLE))

        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        assertEquals(VoiceSheet.Unavailable, vm.sheet())
    }

    @Test
    fun `dismiss cancels recognition and hides the sheet`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        vm.dismiss()
        advanceUntilIdle()

        assertEquals(VoiceState.Idle, voice.state.value)
        assertEquals(VoiceSheet.Hidden, vm.sheet())
    }
}
