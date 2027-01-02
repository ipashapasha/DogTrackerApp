package com.example.dogtracker.ui.today

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.calendar.shift
import com.example.dogtracker.testing.FakeDaos
import com.example.dogtracker.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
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
class TodayViewModelTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val now = Instant.parse("2027-01-01T10:00:00Z")

    private val fleaTick = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.FLEA_TICK, intervalDays = 30)
    private val deworm = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.DEWORM, intervalDays = 90)
    private val bath = ProcedureType(id = 3, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21)
    private val vaccine = ProcedureType(id = 4, dogId = 1, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365)

    private val daos = FakeDaos()
    private val settings = FakeSettingsRepository()
    private val cancelledReminders = mutableListOf<Long>()
    private lateinit var viewModel: TodayViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.types.value = listOf(fleaTick, deworm, bath, vaccine)
        daos.events.value = listOf(
            procedureEvent(id = 10, fleaTick, "2026-11-30T10:00:00Z"), // due 2026-12-30: overdue
            procedureEvent(id = 11, deworm, "2026-10-07T10:00:00Z"), // due 2027-01-05: this week
            procedureEvent(id = 12, vaccine, "2026-03-14T10:00:00Z"), // due 2027-03-14: later
        )
        val dogs = DogRepository(daos.dogDao)
        viewModel = TodayViewModel(
            dogRepository = dogs,
            eventRepository = EventRepository(dogs, daos.eventDao) { now },
            scheduleRepository = ScheduleRepository(dogs, daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC },
            settingsRepository = settings,
            currentDate = flowOf(today),
            cancelReminder = { cancelledReminders += it },
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `items are grouped into sections`() = runTest {
        collectState()
        val sections = state().sections

        assertEquals(listOf(fleaTick.id), sections.overdue.ids())
        assertEquals(listOf(deworm.id), sections.thisWeek.ids())
        assertEquals(listOf(vaccine.id), sections.later.ids())
        assertEquals(listOf(bath.id), sections.neverDone.ids())
        assertEquals(-2L, sections.overdue.single().daysUntil)
    }

    @Test
    fun `unnamed dog has no header`() = runTest {
        collectState()
        assertNull(state().dog)
    }

    @Test
    fun `marking done records a tap event and offers undo`() = runTest {
        collectState()

        viewModel.markDone(bath)
        advanceUntilIdle()

        val event = daos.events.value.single { it.procedureTypeId == bath.id }
        assertEquals(EventSource.TAP, event.source)
        assertEquals(now, event.at)
        assertEquals(DoneMessage(event.id, bath, nextDueDate = LocalDate.of(2027, 1, 22)), state().undo)
        // Next bath is due in 21 days (22 Jan), so it moves from "never done" to "later", before the vaccine (14 Mar).
        assertEquals(listOf(bath.id, vaccine.id), state().sections.later.ids())
        assertEquals(emptyList<Long>(), state().sections.neverDone.ids())
    }

    @Test
    fun `undo deletes the event and clears the message`() = runTest {
        collectState()
        viewModel.markDone(bath)
        advanceUntilIdle()
        val message = state().undo!!

        viewModel.undo(message)
        advanceUntilIdle()

        assertNull(daos.events.value.find { it.id == message.eventId })
        assertNull(state().undo)
        assertEquals(listOf(bath.id), state().sections.neverDone.ids())
    }

    @Test
    fun `dismissing undo keeps the event`() = runTest {
        collectState()
        viewModel.markDone(bath)
        advanceUntilIdle()
        val message = state().undo!!

        viewModel.undoDismissed(message)
        advanceUntilIdle()

        assertEquals(message.eventId, daos.events.value.single { it.procedureTypeId == bath.id }.id)
        assertNull(state().undo)
    }

    @Test
    fun `double tap records only once`() = runTest {
        collectState()

        viewModel.markDone(bath)
        viewModel.markDone(bath)
        advanceUntilIdle()

        assertEquals(1, daos.events.value.count { it.procedureTypeId == bath.id })
    }

    @Test
    fun `marking done removes a showing reminder`() = runTest {
        collectState()

        viewModel.markDone(fleaTick)
        advanceUntilIdle()

        assertEquals(listOf(fleaTick.id), cancelledReminders)
    }

    @Test
    fun `first mark asks for notification permission once`() = runTest {
        collectState()
        assertFalse(state().requestNotificationPermission)

        viewModel.markDone(bath)
        advanceUntilIdle()
        assertTrue(state().requestNotificationPermission)

        viewModel.onNotificationPermissionHandled()
        advanceUntilIdle()
        assertFalse(state().requestNotificationPermission)
        assertTrue(state().notificationPermissionAsked)

        viewModel.markDone(fleaTick)
        advanceUntilIdle()
        assertFalse(state().requestNotificationPermission)
    }

    @Test
    fun `marking a procedure turns its calendar dot into a check`() = runTest {
        collectState()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.calendarMarks.collect {} }
        // 4–10 Jan: deworming is due on 5 Jan (planned).
        viewModel.showCalendarPeriod(CalendarPeriod.of(CalendarView.WEEK, today).shift(1))
        advanceUntilIdle()
        assertEquals(
            listOf(DayMark(deworm.id, CareCategory.MEDS, MarkStatus.PLANNED, "🪱")),
            viewModel.calendarMarks.value[LocalDate.of(2027, 1, 5)],
        )

        // This week: the overdue flea treatment (due 30 Dec) becomes a check today once marked.
        viewModel.showCalendarPeriod(CalendarPeriod.of(CalendarView.WEEK, today))
        advanceUntilIdle()
        assertEquals(MarkStatus.OVERDUE, viewModel.calendarMarks.value.getValue(LocalDate.of(2026, 12, 30)).single().status)
        // Next week's marks come along, ready for a swipe.
        assertEquals(MarkStatus.PLANNED, viewModel.calendarMarks.value.getValue(LocalDate.of(2027, 1, 5)).single().status)

        viewModel.markDone(fleaTick)
        advanceUntilIdle()
        assertEquals(null, viewModel.calendarMarks.value[LocalDate.of(2026, 12, 30)])
        assertEquals(
            listOf(DayMark(fleaTick.id, CareCategory.MEDS, MarkStatus.DONE, "🦟")),
            viewModel.calendarMarks.value[today],
        )
    }

    private fun TestScope.collectState() {
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
    }

    private fun state(): TodayUiState = checkNotNull(viewModel.uiState.value)

    private fun List<DueEntry>.ids() = map { it.item.procedureType.id }

    private fun procedureEvent(id: Long, type: ProcedureType, at: String) = Event(
        id = id,
        dogId = 1,
        kind = EventKind.PROCEDURE,
        procedureTypeId = type.id,
        at = Instant.parse(at),
        source = EventSource.TAP,
        createdAt = Instant.parse(at),
    )
}
