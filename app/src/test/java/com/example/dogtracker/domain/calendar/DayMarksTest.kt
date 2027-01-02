package com.example.dogtracker.domain.calendar

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.data.repo.DueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DayMarksTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val fleaTick = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.FLEA_TICK, intervalDays = 30)
    private val deworm = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.DEWORM, intervalDays = 90)
    private val vaccine = ProcedureType(id = 3, dogId = 1, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365)
    private val nails = ProcedureType(id = 4, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28)
    private val bath = ProcedureType(id = 5, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21)
    private val types = listOf(fleaTick, deworm, vaccine, nails, bath)

    private fun due(type: ProcedureType, date: LocalDate?) = DueItem(type, date, null, isPlanned = false)

    private fun event(id: Long, kind: EventKind, at: String, typeId: Long? = null) = Event(
        id = id, dogId = 1, kind = kind, procedureTypeId = typeId, at = Instant.parse(at),
        weightGrams = if (kind == EventKind.WEIGHT) 18_400 else null, source = EventSource.TAP, createdAt = Instant.parse(at),
    )

    private fun marks(period: CalendarPeriod, events: List<Event> = emptyList(), dueItems: List<DueItem>, plans: List<Plan> = emptyList()) =
        DayMarks.build(period, today, events, types, dueItems, plans, ZoneOffset.UTC)

    @Test
    fun `a past due date without a record is overdue and a future one is planned`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today).shift(1) // 4–10 Jan
        val thisWeek = CalendarPeriod.of(CalendarView.WEEK, today)
        val items = listOf(due(fleaTick, LocalDate.of(2026, 12, 30)), due(deworm, LocalDate.of(2027, 1, 5)))

        assertEquals(
            listOf(DayMark(1, CareCategory.MEDS, MarkStatus.OVERDUE, "🦟")),
            marks(thisWeek, dueItems = items)[LocalDate.of(2026, 12, 30)],
        )
        assertEquals(
            listOf(DayMark(2, CareCategory.MEDS, MarkStatus.PLANNED, "🪱")),
            marks(week, dueItems = items)[LocalDate.of(2027, 1, 5)],
        )
    }

    @Test
    fun `due today is planned, not overdue`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        assertEquals(MarkStatus.PLANNED, marks(week, dueItems = listOf(due(nails, today)))[today]!!.single().status)
    }

    @Test
    fun `recurring procedures repeat inside the period`() {
        val january = CalendarPeriod.of(CalendarView.MONTH, today)
        val result = marks(january, dueItems = listOf(due(bath, LocalDate.of(2027, 1, 4))))

        // Every 21 days from 4 Jan: 4 and 25 Jan are in the January view, 15 Feb is not.
        assertEquals(listOf(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 25)), result.keys.sorted())
        assertEquals(CareCategory.CARE, result.getValue(LocalDate.of(2027, 1, 25)).single().category)
    }

    @Test
    fun `records are done marks in their category, notes are left out`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        val events = listOf(
            event(1, EventKind.PROCEDURE, "2027-01-01T09:00:00Z", typeId = 4),
            event(2, EventKind.WEIGHT, "2026-12-29T10:00:00Z"),
            event(3, EventKind.NOTE, "2026-12-31T10:00:00Z"),
        )
        val result = marks(week, events = events, dueItems = emptyList())

        assertEquals(listOf(DayMark(4, CareCategory.CARE, MarkStatus.DONE, "✂️")), result[today])
        assertEquals(listOf(DayMark(null, CareCategory.WEIGHT, MarkStatus.DONE, "⚖️")), result[LocalDate.of(2026, 12, 29)])
        assertNull(result[LocalDate.of(2026, 12, 31)])
    }

    @Test
    fun `overdue comes first, then done, then planned`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        val events = listOf(event(1, EventKind.PROCEDURE, "2026-12-30T09:00:00Z", typeId = 4))
        val result = marks(
            week,
            events = events,
            dueItems = listOf(due(fleaTick, LocalDate.of(2026, 12, 30))),
        )
        assertEquals(listOf(MarkStatus.OVERDUE, MarkStatus.DONE), result.getValue(LocalDate.of(2026, 12, 30)).map { it.status })
    }

    @Test
    fun `later open plans show as planned, never-done procedures don't show`() {
        val march = CalendarPeriod.of(CalendarView.MONTH, LocalDate.of(2027, 3, 1))
        val plans = listOf(Plan(id = 1, dogId = 1, procedureTypeId = 3, dueDate = LocalDate.of(2027, 3, 14)))
        val result = marks(march, dueItems = listOf(due(nails, null)), plans = plans)

        assertEquals(listOf(DayMark(3, CareCategory.VET, MarkStatus.PLANNED, "💉")), result[LocalDate.of(2027, 3, 14)])
        assertEquals(1, result.size)
    }

    @Test
    fun `a custom procedure is marked with its own emoji, or its category's until one is picked`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        val ears = ProcedureType(id = 7, dogId = 1, name = "Уши", intervalDays = 14, category = CareCategory.VET, emoji = "👂")
        val teeth = ProcedureType(id = 8, dogId = 1, name = "Зубы", intervalDays = 7, category = CareCategory.CARE)
        val result = DayMarks.build(
            week, today, emptyList(), types + ears + teeth,
            listOf(due(ears, LocalDate.of(2027, 1, 2)), due(teeth, LocalDate.of(2027, 1, 3))), emptyList(), ZoneOffset.UTC,
        )

        assertEquals("👂", result.getValue(LocalDate.of(2027, 1, 2)).single().emoji)
        assertEquals("🐾", result.getValue(LocalDate.of(2027, 1, 3)).single().emoji)
    }

    @Test
    fun `built-ins keep their emoji whatever is stored`() {
        assertEquals(
            listOf("🦟", "🪱", "💉", "✂️", "🛁"),
            types.map { it.copy(emoji = "⭐").displayEmoji },
        )
    }
}
