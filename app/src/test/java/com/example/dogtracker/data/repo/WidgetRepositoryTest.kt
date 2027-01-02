package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class WidgetRepositoryTest {
    private val daos = FakeDaos()
    private val dogs = DogRepository(daos.dogDao)
    private val repository = WidgetRepository(
        ScheduleRepository(dogs, daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC },
        flowOf(LocalDate.of(2027, 1, 2)),
    )

    private val fleas = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.FLEA_TICK, intervalDays = 30)
    private val bath = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21)

    private fun done(id: Long, type: ProcedureType, at: String) = Event(
        id = id, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = type.id, at = Instant.parse(at),
        source = EventSource.TAP, createdAt = Instant.parse(at),
    )

    @Test
    fun `the widgets read the same schedule as the app`() = runTest {
        daos.types.value = listOf(fleas, bath)
        daos.events.value = listOf(
            // Fleas due 31 Dec: two days overdue. Bath done on 31 Dec.
            done(10, fleas, "2026-12-01T10:00:00Z"),
            done(11, bath, "2026-12-31T10:00:00Z"),
        )

        val next = repository.observeNextEvent().first().event as NextEvent.Overdue
        assertEquals(fleas.id, next.item.procedureType.id)
        assertEquals(2, next.days)

        // 31 Dec: the overdue fleas and the bath done that day; the widget shows the overdue one.
        val day = repository.observeTwoWeeks().first().days.single { it.date == LocalDate.of(2026, 12, 31) }
        assertEquals(MarkStatus.OVERDUE, day.mark)
        assertEquals(setOf(MarkStatus.OVERDUE, MarkStatus.DONE), day.marks.map { it.status }.toSet())
    }
}
