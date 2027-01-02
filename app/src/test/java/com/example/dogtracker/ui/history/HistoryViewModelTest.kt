package com.example.dogtracker.ui.history

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.time.LocalDateTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val daos = FakeDaos()
    private lateinit var viewModel: HistoryViewModel

    private val vaccine = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365)
    private val bathType = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21)
    private val vaccination = Event(
        id = 10, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = 1, at = Instant.parse("2026-12-31T10:00:00Z"),
        drug = "нобивак", source = EventSource.VOICE, createdAt = now,
    )
    private val weight = Event(
        id = 11, dogId = 1, kind = EventKind.WEIGHT, at = Instant.parse("2026-12-30T10:00:00Z"),
        weightGrams = 18_597, rawValue = "41 lb", source = EventSource.VOICE, createdAt = now,
    )
    // Saved before grooming got notes: the remark ended up as a drug.
    private val bath = Event(
        id = 12, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = 2, at = Instant.parse("2026-12-29T10:00:00Z"),
        drug = "шампунем", source = EventSource.VOICE, createdAt = now,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.types.value = listOf(vaccine, bathType)
        daos.events.value = listOf(vaccination, weight, bath)
        // The vaccination closed this plan.
        daos.plans.value = listOf(Plan(id = 20, dogId = 1, procedureTypeId = 1, dueDate = LocalDate.of(2026, 12, 31), doneEventId = 10))
        val dogs = DogRepository(daos.dogDao)
        viewModel = HistoryViewModel(
            EventRepository(dogs, daos.eventDao) { now },
            RecordRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC }),
            flowOf(LocalDate.of(2027, 1, 1)),
            { now },
        ) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun state() = viewModel.uiState.value!!

    private fun item(id: Long) = state().days.flatMap { it.items }.first { it.event.id == id }

    @Test
    fun `deleting reopens the plan and undo restores both`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.delete(item(10))
        advanceUntilIdle()
        assertEquals(listOf(11L, 12L), daos.events.value.map { it.id })
        assertNull(daos.plans.value.single().doneEventId)

        viewModel.undoDelete(state().deleted!!)
        advanceUntilIdle()
        assertEquals(vaccination, daos.events.value.first { it.id == 10L })
        assertEquals(10L, daos.plans.value.single().doneEventId)
        assertNull(state().deleted)
    }

    @Test
    fun `a dismissed delete stays deleted and clears the message`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.delete(item(11))
        advanceUntilIdle()
        viewModel.deleteDismissed(state().deleted!!)
        advanceUntilIdle()

        assertNull(state().deleted)
        assertTrue(daos.events.value.none { it.id == 11L })
    }

    @Test
    fun `cancelling an edit closes the sheet and changes nothing`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.startEdit(item(10))
        advanceUntilIdle()
        viewModel.cancelEdit()
        advanceUntilIdle()

        assertNull(state().editing)
        assertEquals(vaccination, daos.events.value.first { it.id == 10L })
    }

    @Test
    fun `an edit changes date and drug and marks the record edited`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.startEdit(item(10))
        advanceUntilIdle()
        assertEquals(10L, state().editing!!.event.id)

        viewModel.saveEdit(item(10), LocalDateTime.of(2026, 12, 29, 9, 0), "  Рабиджен ", null, null)
        advanceUntilIdle()

        val edited = daos.events.value.first { it.id == 10L }
        assertEquals(Instant.parse("2026-12-29T09:00:00Z"), edited.at)
        assertEquals("Рабиджен", edited.drug)
        assertEquals(now, edited.editedAt)
        assertNull(state().editing)
    }

    @Test
    fun `vaccinations show a drug, grooming shows a note`() = runTest {
        collectState()
        advanceUntilIdle()

        assertTrue(item(10).showsDrug)
        assertNull(item(10).noteText)
        assertFalse(item(12).showsDrug)
        assertEquals("шампунем", item(12).noteText)
    }

    @Test
    fun `a grooming edit saves the note and drops the old drug`() = runTest {
        collectState()
        advanceUntilIdle()

        // What the sheet passes for grooming: a blank drug and the note field.
        viewModel.saveEdit(item(12), item(12).localAt, "", null, " новый шампунь ")
        advanceUntilIdle()
        var edited = daos.events.value.first { it.id == 12L }
        assertEquals("новый шампунь", edited.note)
        assertNull(edited.drug)

        viewModel.saveEdit(item(12), item(12).localAt, "", null, "  ")
        advanceUntilIdle()
        edited = daos.events.value.first { it.id == 12L }
        assertNull(edited.note)
        assertNull(item(12).noteText)
    }

    @Test
    fun `an edit can't move a record past now`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.saveEdit(item(10), LocalDateTime.of(2027, 1, 1, 23, 0), null, null, null)
        advanceUntilIdle()

        assertEquals(now, daos.events.value.first { it.id == 10L }.at)
    }

    @Test
    fun `a corrected weight drops the spoken pounds`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.saveEdit(item(11), item(11).localAt, null, 18_800, null)
        advanceUntilIdle()

        val edited = daos.events.value.first { it.id == 11L }
        assertEquals(18_800, edited.weightGrams)
        assertNull(edited.rawValue)
    }

    @Test
    fun `the filter narrows the list but empty filters are not an empty history`() = runTest {
        collectState()
        viewModel.setFilter(HistoryFilter.NOTES)
        advanceUntilIdle()

        assertTrue(state().days.isEmpty())
        assertEquals(false, state().noRecords)
    }
}
