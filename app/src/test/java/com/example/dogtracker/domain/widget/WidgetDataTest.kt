package com.example.dogtracker.domain.widget

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MarkStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class WidgetDataTest {
    // Saturday 2 Jan 2027, as in the mockups.
    private val today = LocalDate.of(2027, 1, 2)

    private fun type(id: Long, kind: BuiltInProcedure) = ProcedureType(id = id, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)

    private fun item(id: Long, kind: BuiltInProcedure, due: LocalDate?) = DueItem(type(id, kind), due, lastDoneOn = null, isPlanned = false)

    @Test
    fun `overdue comes first, the longest overdue one`() {
        val items = listOf(
            item(1, BuiltInProcedure.FLEA_TICK, today.plusDays(1)),
            item(2, BuiltInProcedure.DEWORM, today.minusDays(2)),
            item(3, BuiltInProcedure.NAILS, today.minusDays(5)),
            item(4, BuiltInProcedure.BATH, today),
        )
        val next = NextEvent.from(items, today)
        assertEquals(NextEvent.Overdue(items[2], days = 5), next)
    }

    @Test
    fun `then what's due today, then the nearest ahead`() {
        val tomorrow = item(1, BuiltInProcedure.FLEA_TICK, today.plusDays(1))
        val later = item(2, BuiltInProcedure.VACCINE, today.plusDays(40))
        val bath = item(3, BuiltInProcedure.BATH, today)
        assertEquals(NextEvent.Today(bath), NextEvent.from(listOf(tomorrow, later, bath), today))
        assertEquals(NextEvent.Upcoming(tomorrow, days = 1), NextEvent.from(listOf(later, tomorrow), today))
        assertEquals(NextEvent.Upcoming(later, days = 40), NextEvent.from(listOf(later), today))
    }

    @Test
    fun `procedures without a due date don't count, and none left means nothing`() {
        val never = item(1, BuiltInProcedure.NAILS, null)
        assertEquals(NextEvent.Nothing, NextEvent.from(listOf(never), today))
        assertEquals(NextEvent.Nothing, NextEvent.from(emptyList(), today))
    }

    @Test
    fun `a tie goes to the first procedure`() {
        val a = item(5, BuiltInProcedure.BATH, today.plusDays(3))
        val b = item(2, BuiltInProcedure.NAILS, today.plusDays(3))
        assertEquals(NextEvent.Upcoming(b, days = 3), NextEvent.from(listOf(a, b), today))
    }

    @Test
    fun `two weeks run from this Monday to next Sunday, the other month dimmed`() {
        val weeks = TwoWeeks.build(today, emptyMap())

        assertEquals(YearMonth.of(2027, 1), weeks.month)
        assertEquals(14, weeks.days.size)
        assertEquals(LocalDate.of(2026, 12, 28), weeks.days.first().date)
        assertEquals(LocalDate.of(2027, 1, 10), weeks.days.last().date)
        assertEquals(2, weeks.weeks.size)
        assertEquals(listOf(false, false, false, false, true, true, true), weeks.weeks[0].map { it.inMonth })
        assertTrue(weeks.days.single { it.date == today }.isToday)
        assertEquals(1, weeks.days.count { it.isToday })
    }

    @Test
    fun `a day shows one mark, overdue over planned over done`() {
        val flea = DayMark(1, CareCategory.MEDS, MarkStatus.DONE)
        val marks = mapOf(
            LocalDate.of(2026, 12, 30) to listOf(flea, DayMark(2, CareCategory.MEDS, MarkStatus.OVERDUE)),
            LocalDate.of(2027, 1, 5) to listOf(DayMark(3, CareCategory.CARE, MarkStatus.PLANNED), flea),
            LocalDate.of(2027, 1, 7) to listOf(flea),
        )
        val days = TwoWeeks.build(today, marks).days.associateBy { it.date }

        assertEquals(MarkStatus.OVERDUE, days.getValue(LocalDate.of(2026, 12, 30)).mark)
        assertEquals(MarkStatus.PLANNED, days.getValue(LocalDate.of(2027, 1, 5)).mark)
        assertEquals(MarkStatus.DONE, days.getValue(LocalDate.of(2027, 1, 7)).mark)
        assertNull(days.getValue(LocalDate.of(2027, 1, 8)).mark)
        // All of them stay for TalkBack.
        assertEquals(2, days.getValue(LocalDate.of(2027, 1, 5)).marks.size)
    }

    @Test
    fun `on a Sunday the calendar starts on the Monday before`() {
        val sunday = LocalDate.of(2027, 1, 31)
        val weeks = TwoWeeks.build(sunday, emptyMap())
        assertEquals(LocalDate.of(2027, 1, 25), weeks.days.first().date)
        assertEquals(LocalDate.of(2027, 2, 7), weeks.days.last().date)
        // The second week is mostly February, dimmed against January.
        assertFalse(weeks.days.last().inMonth)
    }
}
