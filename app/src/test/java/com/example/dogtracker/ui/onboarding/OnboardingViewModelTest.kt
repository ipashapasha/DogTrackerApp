package com.example.dogtracker.ui.onboarding

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.testing.FakeDaos
import com.example.dogtracker.testing.FakeSettingsRepository
import com.example.dogtracker.ui.dog.ProfileField
import com.example.dogtracker.ui.voice.CaptureMode
import com.example.dogtracker.ui.voice.CapturedPhrase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val today = LocalDate.of(2027, 1, 1)
    private val daos = FakeDaos()
    private val settings = FakeSettingsRepository()
    private lateinit var viewModel: OnboardingViewModel

    private val fleaTickId = 1L
    private val nailsId = 4L

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.types.value = BuiltInProcedure.entries.mapIndexed { i, kind ->
            ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
        }
        val dogs = DogRepository(daos.dogDao)
        viewModel = OnboardingViewModel(
            dogs,
            EventRepository(dogs, daos.eventDao) { now },
            RecordRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC }),
            ParserContextRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC }),
            settings,
            flowOf(today),
            { now },
        ) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun say(mode: CaptureMode, phrase: String) =
        viewModel.onPhrase(CapturedPhrase(mode, listOf(phrase), EventSource.VOICE), Lang.RU)

    @Test
    fun `shown for an unnamed dog until skipped`() = runTest {
        advanceUntilIdle()
        assertEquals(true, viewModel.show.value)

        viewModel.skip()
        advanceUntilIdle()
        assertEquals(false, viewModel.show.value)
    }

    @Test
    fun `a profile phrase fills the fields and marks them as voice-filled`() = runTest {
        say(CaptureMode.PROFILE, "Арчи, бордер-колли, родился в марте двадцать третьего, весит восемнадцать четыреста")
        advanceUntilIdle()

        val form = viewModel.form
        assertEquals("Арчи", form.name)
        assertEquals("бордер-колли", form.breed)
        assertEquals(LocalDate.of(2023, 3, 1), form.birthDate)
        assertFalse(form.birthDayKnown)
        assertEquals(18_400, form.weightGrams)
        assertEquals(ProfileField.entries.toSet(), form.voiceFilled.toSet())

        // A second phrase changes only what it says.
        say(CaptureMode.PROFILE, "Бим")
        advanceUntilIdle()
        assertEquals("Бим", form.name)
        assertEquals("бордер-колли", form.breed)
    }

    @Test
    fun `last-done dates come from a phrase or a tap`() = runTest {
        advanceUntilIdle()
        say(CaptureMode.LAST_DONE, "клещи неделю назад, когти вчера")
        advanceUntilIdle()

        val rows = viewModel.uiState.value.rows.associateBy { it.type.id }
        assertEquals(LastDone(today.minusDays(7), byVoice = true), rows[fleaTickId]!!.lastDone)
        assertEquals(LastDone(today.minusDays(1), byVoice = true), rows[nailsId]!!.lastDone)

        viewModel.setLastDone(nailsId, null)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.rows.first { it.type.id == nailsId }.lastDone)
    }

    @Test
    fun `next goes to the last-done step without the old phrase, back returns`() = runTest {
        advanceUntilIdle()
        say(CaptureMode.PROFILE, "Арчи")
        advanceUntilIdle()
        assertEquals(OnboardingStep.PROFILE, viewModel.uiState.value.step)
        assertEquals("Арчи", viewModel.uiState.value.phrase)

        viewModel.next()
        advanceUntilIdle()
        assertEquals(OnboardingStep.LAST_DONE, viewModel.uiState.value.step)
        assertNull(viewModel.uiState.value.phrase)

        viewModel.back()
        advanceUntilIdle()
        assertEquals(OnboardingStep.PROFILE, viewModel.uiState.value.step)
        assertEquals("Арчи", viewModel.form.name)
    }

    @Test
    fun `future dates in a last-done phrase are ignored`() = runTest {
        advanceUntilIdle()
        say(CaptureMode.LAST_DONE, "прививка через неделю, когти вчера")
        advanceUntilIdle()

        val done = viewModel.uiState.value.rows.filter { it.lastDone != null }.map { it.type.id }
        assertEquals(listOf(nailsId), done)
    }

    @Test
    fun `a typed weight and a tap for today keep their source and the current time`() = runTest {
        advanceUntilIdle()
        viewModel.form.name = "  Бим "
        viewModel.form.weight = "18,5"
        viewModel.form.chipNumber = "643 098 100 012 345"
        viewModel.form.tattooNumber = "abc 1234"
        viewModel.setLastDone(nailsId, today)
        advanceUntilIdle()

        viewModel.finish()
        advanceUntilIdle()

        val dog = daos.dogs.value.single()
        assertEquals("Бим", dog.name)
        assertEquals("643098100012345", dog.chipNumber)
        assertEquals("ABC 1234", dog.tattooNumber)
        val weight = daos.events.value.single { it.kind == EventKind.WEIGHT }
        assertEquals(18_500, weight.weightGrams)
        assertEquals(EventSource.TEXT, weight.source)
        val nails = daos.events.value.single { it.kind == EventKind.PROCEDURE }
        assertEquals(now, nails.at)
        assertEquals(EventSource.TAP, nails.source)
    }

    @Test
    fun `finish saves the profile, the weight and the last-done marks`() = runTest {
        advanceUntilIdle()
        say(CaptureMode.PROFILE, "Арчи, бордер-колли, март двадцать третьего, восемнадцать кило")
        say(CaptureMode.LAST_DONE, "клещи неделю назад")
        advanceUntilIdle()

        // A double tap saves once.
        viewModel.finish()
        viewModel.finish()
        advanceUntilIdle()

        val dog = daos.dogs.value.single()
        assertEquals("Арчи", dog.name)
        assertFalse(dog.birthDayKnown)
        val weight = daos.events.value.single { it.kind == EventKind.WEIGHT }
        assertEquals(18_000, weight.weightGrams)
        assertEquals(EventSource.VOICE, weight.source)
        val flea = daos.events.value.single { it.kind == EventKind.PROCEDURE }
        assertEquals(fleaTickId, flea.procedureTypeId)
        assertEquals(Instant.parse("2026-12-25T12:00:00Z"), flea.at)
        assertTrue(settings.onboardingDone.value)
        assertEquals(false, viewModel.show.value)
    }
}
