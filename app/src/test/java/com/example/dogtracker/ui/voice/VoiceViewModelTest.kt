package com.example.dogtracker.ui.voice

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.ScheduleRepository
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceViewModelTest {
    // Friday 1 Jan 2027, noon UTC.
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val daos = FakeDaos()
    private val settings = FakeSettingsRepository()
    private val cancelledReminders = mutableListOf<Long>()

    private val dewormId = 2L
    private val vaccineId = 3L
    private val nailsId = 4L
    private val bathId = 5L

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.types.value = BuiltInProcedure.entries.mapIndexed { i, kind ->
            ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(voice: FakeVoiceInput = FakeVoiceInput()): VoiceViewModel {
        val dogs = DogRepository(daos.dogDao)
        val contexts = ParserContextRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC })
        val records = RecordRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC })
        val schedule = ScheduleRepository(dogs, daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC }
        return VoiceViewModel(voice, contexts, records, schedule, settings) { cancelledReminders += it }
    }

    private fun VoiceViewModel.sheet() = uiState.value.sheet

    private fun VoiceViewModel.review() = when (val sheet = sheet()) {
        is VoiceSheet.Confirm -> sheet.review
        is VoiceSheet.ClarifyWeight -> sheet.review
        else -> error("no review in $sheet")
    }

    private fun weightEvent(grams: Int) =
        Event(id = 1, dogId = 1, kind = EventKind.WEIGHT, at = now, weightGrams = grams, source = EventSource.TAP, createdAt = now)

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
    fun `a confident phrase is saved right away and can be undone`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        voice.state.value = VoiceState.Result(listOf("вес кило", "вес 18 и 6"), emptyList())
        advanceUntilIdle()

        assertEquals(VoiceSheet.Hidden, vm.sheet())
        val event = daos.events.value.single()
        assertEquals(EventKind.WEIGHT, event.kind)
        assertEquals(18_600, event.weightGrams)
        assertEquals(EventSource.VOICE, event.source)

        vm.undo(vm.uiState.value.saved!!)
        advanceUntilIdle()
        assertTrue(daos.events.value.isEmpty())
        assertNull(vm.uiState.value.saved)
    }

    @Test
    fun `a procedure by voice closes its reminder`() = runTest {
        val vm = viewModel()

        vm.submitText("искупал вчера вечером")
        advanceUntilIdle()

        val event = daos.events.value.single()
        assertEquals(bathId, event.procedureTypeId)
        assertEquals(Instant.parse("2026-12-31T20:00:00Z"), event.at)
        assertEquals(EventSource.TEXT, event.source)
        assertEquals(listOf(bathId), cancelledReminders)
        assertEquals(LocalDate.of(2027, 1, 21), vm.uiState.value.saved!!.items.single().nextDue)
    }

    @Test
    fun `the parser gets the last weight and known drugs from the database`() = runTest {
        daos.events.value = listOf(
            weightEvent(18_400),
            Event(id = 2, dogId = 1, kind = EventKind.PROCEDURE, at = now, drug = "Мильбемакс", source = EventSource.VOICE, createdAt = now),
        )
        val vm = viewModel()

        vm.submitText("вес 21 кг")
        advanceUntilIdle()
        assertTrue(DraftFlag.WEIGHT_JUMP in vm.review().drafts.single().draft.flags)
        vm.dismiss()

        // A drug already used in a record is known, so the phrase is saved without review.
        vm.submitText("дал мильбемакс от глистов")
        advanceUntilIdle()
        assertEquals(VoiceSheet.Hidden, vm.sheet())
        assertEquals(dewormId, daos.events.value.last().procedureTypeId)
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
        assertEquals(nailsId, daos.events.value.single().procedureTypeId)
    }

    @Test
    fun `several records go to review and only the checked ones are saved`() = runTest {
        val vm = viewModel()
        vm.submitText("подстриг когти и искупал")
        advanceUntilIdle()
        assertEquals(2, vm.review().drafts.size)
        assertTrue(daos.events.value.isEmpty())

        vm.toggleDraft(1)
        vm.saveReview()
        advanceUntilIdle()

        assertEquals(listOf(nailsId), daos.events.value.map { it.procedureTypeId })
        assertEquals(VoiceSheet.Hidden, vm.sheet())
    }

    @Test
    fun `a date said during review corrects the drafts`() = runTest {
        val vm = viewModel()
        vm.submitText("клещи и вес 18 и 6")
        advanceUntilIdle()

        vm.startCorrection(MicPermission.GRANTED)
        advanceUntilIdle()
        // A typed phrase is corrected by typing.
        assertTrue(vm.sheet() is VoiceSheet.Typing)
        vm.submitText("нет, позавчера")
        advanceUntilIdle()

        val dates = vm.review().drafts.map { it.draft.at.toLocalDate() }
        assertEquals(listOf(LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 30)), dates)
        assertTrue(daos.events.value.isEmpty())
    }

    @Test
    fun `a weight said during review replaces the weight`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()
        voice.state.value = VoiceState.Result(listOf("клещи вчера, вес 18 и 6"), emptyList())
        advanceUntilIdle()

        vm.startCorrection(MicPermission.GRANTED)
        advanceUntilIdle()
        assertTrue(vm.sheet() is VoiceSheet.Listening)
        voice.state.value = VoiceState.Result(listOf("вес восемнадцать и восемь"), emptyList())
        advanceUntilIdle()

        val review = vm.review()
        assertEquals(2, review.drafts.size)
        assertEquals(18_800, review.drafts[1].draft.weightGrams)
    }

    @Test
    fun `a correction that changes nothing is reported`() = runTest {
        val vm = viewModel()
        vm.submitText("когти и купание")
        advanceUntilIdle()
        vm.startCorrection(MicPermission.GRANTED)

        vm.submitText("ну")
        advanceUntilIdle()

        assertTrue(vm.review().correctionMissed)
    }

    @Test
    fun `backing out of a correction returns to the review`() = runTest {
        val vm = viewModel()
        vm.submitText("когти и купание")
        advanceUntilIdle()
        vm.startCorrection(MicPermission.GRANTED)

        vm.dismiss()
        advanceUntilIdle()
        assertTrue(vm.sheet() is VoiceSheet.Confirm)

        vm.dismiss()
        advanceUntilIdle()
        assertEquals(VoiceSheet.Hidden, vm.sheet())
        assertTrue(daos.events.value.isEmpty())
    }

    @Test
    fun `a future procedure is saved as a plan`() = runTest {
        val vm = viewModel()
        vm.submitText("прививка от бешенства 14 марта")
        advanceUntilIdle()
        assertTrue(vm.sheet() is VoiceSheet.Confirm)

        vm.saveReview()
        advanceUntilIdle()

        assertTrue(daos.events.value.isEmpty())
        val plan = daos.plans.value.single()
        assertEquals(vaccineId, plan.procedureTypeId)
        assertEquals(LocalDate.of(2027, 3, 14), plan.dueDate)
        assertTrue(vm.uiState.value.saved!!.items.single().isPlan)

        vm.undo(vm.uiState.value.saved!!)
        advanceUntilIdle()
        assertTrue(daos.plans.value.isEmpty())
    }

    @Test
    fun `a procedure said for next week is a plan, not done today`() = runTest {
        val vm = viewModel()
        vm.submitText("прививка через неделю")
        advanceUntilIdle()
        // Not saved right away: a plan gets a look first.
        assertTrue(vm.sheet() is VoiceSheet.Confirm)

        vm.saveReview()
        advanceUntilIdle()

        assertTrue(daos.events.value.isEmpty())
        assertEquals(LocalDate.of(2027, 1, 8), daos.plans.value.single().dueDate)
    }

    @Test
    fun `date and drug can be changed by tap`() = runTest {
        val vm = viewModel()
        vm.submitText("глистогонное мильбемакс и когти")
        advanceUntilIdle()

        vm.setDraftDate(0, LocalDate.of(2026, 12, 28), LocalTime.of(9, 30))
        vm.setDraftDrug(0, "  Дронтал ")
        vm.saveReview()
        advanceUntilIdle()

        val deworm = daos.events.value.first { it.procedureTypeId == dewormId }
        assertEquals(Instant.parse("2026-12-28T09:30:00Z"), deworm.at)
        assertEquals("Дронтал", deworm.drug)
    }

    @Test
    fun `a word after a grooming procedure is saved as its note, not a drug`() = runTest {
        val vm = viewModel()
        vm.submitText("помыли шампунем")
        advanceUntilIdle()
        vm.saveReview()
        advanceUntilIdle()

        val bath = daos.events.value.single { it.procedureTypeId == bathId }
        assertEquals("шампунем", bath.note)
        assertNull(bath.drug)
    }

    @Test
    fun `a grooming note can be changed by tap`() = runTest {
        val vm = viewModel()
        vm.submitText("помыли шампунем")
        advanceUntilIdle()

        vm.setDraftNote(0, "  новый шампунь ")
        vm.saveReview()
        advanceUntilIdle()

        val bath = daos.events.value.single { it.procedureTypeId == bathId }
        assertEquals("новый шампунь", bath.note)
        assertNull(bath.drug)
    }

    @Test
    fun `a weight chosen next to other records goes back to the review`() = runTest {
        val vm = viewModel()
        vm.submitText("вес и когти")
        advanceUntilIdle()
        assertTrue(vm.sheet() is VoiceSheet.ClarifyWeight)

        vm.chooseWeight(18_500)
        advanceUntilIdle()

        // Two records: they get a look before saving.
        val review = (vm.sheet() as VoiceSheet.Confirm).review
        assertEquals(18_500, review.drafts.first { it.draft.kind == DraftKind.WEIGHT }.draft.weightGrams)
        assertTrue(daos.events.value.isEmpty())

        vm.saveReview()
        advanceUntilIdle()
        assertEquals(2, daos.events.value.size)
    }

    @Test
    fun `blank text and an empty partial are ignored`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.openKeyboard()
        vm.submitText("   ")
        advanceUntilIdle()
        assertEquals(VoiceSheet.Typing(""), vm.sheet())

        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()
        vm.acceptPartial()
        advanceUntilIdle()
        assertTrue(vm.sheet() is VoiceSheet.Listening)
        assertTrue(daos.events.value.isEmpty())
    }

    @Test
    fun `unchecking every draft saves nothing`() = runTest {
        val vm = viewModel()
        vm.submitText("глистогонное мильбемакс и когти")
        advanceUntilIdle()

        vm.toggleDraft(0)
        vm.toggleDraft(1)
        vm.saveReview()
        advanceUntilIdle()

        assertTrue(daos.events.value.isEmpty())
    }

    @Test
    fun `a missing weight is asked with the last weight as an option`() = runTest {
        daos.events.value = listOf(weightEvent(18_400))
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        vm.onMicClick(MicPermission.GRANTED)
        advanceUntilIdle()

        voice.state.value = VoiceState.Result(listOf("вес кило"), emptyList())
        advanceUntilIdle()
        val sheet = vm.sheet() as VoiceSheet.ClarifyWeight
        assertEquals(listOf(18_400), sheet.options)
        assertTrue(sheet.firstIsLast)

        vm.chooseWeight(18_600)
        advanceUntilIdle()
        assertEquals(VoiceSheet.Hidden, vm.sheet())
        assertEquals(18_600, daos.events.value.last().weightGrams)
    }

    @Test
    fun `nothing understood can be kept as a note`() = runTest {
        val vm = viewModel()
        vm.submitText("ну нет")
        advanceUntilIdle()
        assertEquals(VoiceSheet.ClarifyNothing("ну нет", EventSource.TEXT), vm.sheet())

        vm.saveAsNote()
        advanceUntilIdle()

        val note = daos.events.value.single()
        assertEquals(EventKind.NOTE, note.kind)
        assertEquals("ну нет", note.note)
    }

    @Test
    fun `a captured phrase goes to the screen that asked and is not saved`() = runTest {
        val voice = FakeVoiceInput()
        val vm = viewModel(voice)
        val captured = mutableListOf<CapturedPhrase>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.captures.collect { captured += it } }

        vm.capture(CaptureMode.PROFILE, MicPermission.GRANTED)
        advanceUntilIdle()
        voice.state.value = VoiceState.Result(listOf("Арчи бордер-колли", "арчи бордер колли"), emptyList())
        advanceUntilIdle()

        assertEquals(listOf(CapturedPhrase(CaptureMode.PROFILE, listOf("Арчи бордер-колли", "арчи бордер колли"), EventSource.VOICE)), captured)
        assertEquals(VoiceSheet.Hidden, vm.sheet())
        assertTrue(daos.events.value.isEmpty())

        // The next phrase is a normal one again.
        vm.submitText("подстриг когти")
        advanceUntilIdle()
        assertEquals(1, captured.size)
        assertEquals(nailsId, daos.events.value.single().procedureTypeId)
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
