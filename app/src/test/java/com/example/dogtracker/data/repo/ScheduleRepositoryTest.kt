package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ScheduleRepositoryTest {
    private val daos = FakeDaos()
    private val repository = ScheduleRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC }

    @Test
    fun `keywords are the name's words without short ones`() {
        assertEquals(listOf("чистка", "ушей", "клещей"), ScheduleRepository.keywordsFor("Чистка ушей от клещей"))
        assertEquals(listOf("ear", "cleaning"), ScheduleRepository.keywordsFor("Ear-cleaning, 2x"))
        assertTrue(ScheduleRepository.keywordsFor("  ").isEmpty())
    }

    @Test
    fun `a custom procedure is trimmed, gets keywords and defaults to care`() = runTest {
        val id = repository.addCustomProcedure("  Чистка ушей ", 14)

        val type = daos.types.value.single { it.id == id }
        assertEquals("Чистка ушей", type.name)
        assertEquals(listOf("чистка", "ушей"), type.keywords)
        assertEquals(14, type.intervalDays)
        assertEquals(CareCategory.CARE, type.category)
        assertEquals(daos.dogs.value.single().id, type.dogId)

        val pills = repository.addCustomProcedure("Таблетки для сердца", 1, CareCategory.MEDS)
        assertEquals(CareCategory.MEDS, daos.types.value.single { it.id == pills }.category)
    }

    @Test
    fun `a plan sets the due date of a procedure never done`() = runTest {
        val dogId = DogRepository(daos.dogDao).currentDogId()
        daos.types.value = listOf(ProcedureType(id = 1, dogId = dogId, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365))
        assertEquals(null, repository.observeDueItems().first().single().dueDate)

        repository.addPlan(1, LocalDate.of(2027, 3, 14))

        val item = repository.observeDueItems().first().single()
        assertEquals(LocalDate.of(2027, 3, 14), item.dueDate)
        assertTrue(item.isPlanned)
    }

    @Test
    fun `marking reminded stores the time on each procedure`() = runTest {
        val dogId = DogRepository(daos.dogDao).currentDogId()
        daos.types.value = listOf(
            ProcedureType(id = 1, dogId = dogId, builtIn = BuiltInProcedure.NAILS, intervalDays = 28),
            ProcedureType(id = 2, dogId = dogId, builtIn = BuiltInProcedure.BATH, intervalDays = 21),
        )
        val at = Instant.parse("2027-01-01T10:00:00Z")

        repository.markReminded(listOf(2), at)

        assertEquals(listOf(null, at), daos.types.value.sortedBy { it.id }.map { it.lastReminderAt })
    }

    @Test
    fun `observers share one schedule instead of querying it each`() = runTest {
        val shared = ScheduleRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, daos.planDao, backgroundScope) { ZoneOffset.UTC }
        val today = LocalDate.of(2027, 1, 2)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        // Today, the calendar and a widget redraw, all at once.
        backgroundScope.launch(dispatcher) { shared.observeDueItems().collect {} }
        backgroundScope.launch(dispatcher) { shared.observeDueItems().collect {} }
        backgroundScope.launch(dispatcher) { shared.observeDayMarks(CalendarPeriod.of(CalendarView.WEEK, today), today).collect {} }
        runCurrent()

        assertEquals(1, daos.plans.subscriptionCount.value)
        assertEquals(1, daos.types.subscriptionCount.value)
    }

    @Test
    fun `a shared schedule doesn't hand a late observer stale data`() = runTest {
        val shared = ScheduleRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, daos.planDao, backgroundScope) { ZoneOffset.UTC }
        daos.types.value = listOf(ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21))
        assertEquals(1, shared.observeDueItems().first().size)

        // Everyone left long enough ago for the sharing to stop; then the data changed.
        advanceTimeBy(10_000)
        daos.types.value = daos.types.value + ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28)

        assertEquals(2, shared.observeDueItems().first().size)
    }

    @Test
    fun `a read right after a write sees it, even while the schedule is shared`() = runTest {
        val shared = ScheduleRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, daos.planDao, backgroundScope) { ZoneOffset.UTC }
        daos.types.value = listOf(ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21))
        backgroundScope.launch { shared.observeDueItems().collect {} }
        runCurrent()

        // The voice sheet saves a record and at once asks for the next due dates.
        daos.types.value = daos.types.value + ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28)

        assertEquals(2, shared.currentDueItems().size)
    }
}
