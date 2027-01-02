package com.example.dogtracker.domain.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class CalendarPeriodTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val ru = Locale.forLanguageTag("ru-RU")
    private val en = Locale.forLanguageTag("en-US")

    @Test
    fun `the week of 1 January 2027 runs Monday 28 December to Sunday 3 January`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        assertEquals(LocalDate.of(2026, 12, 28), week.start)
        assertEquals(LocalDate.of(2027, 1, 3), week.end)
        assertEquals(7, week.days.size)
        assertEquals("28 дек – 3 янв", week.label(ru))
        assertEquals("Dec 28 – Jan 3", week.label(en))
    }

    @Test
    fun `a week inside one month names the month once`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, LocalDate.of(2027, 1, 7))
        assertEquals("4–10 янв", week.label(ru))
        assertEquals("Jan 4–10", week.label(en))
    }

    @Test
    fun `months show only the rows they need`() {
        val january = CalendarPeriod.of(CalendarView.MONTH, today)
        assertEquals(35, january.days.size)
        assertEquals(LocalDate.of(2026, 12, 28), january.days.first())
        assertEquals(LocalDate.of(2027, 1, 31), january.days.last())
        assertEquals("Январь 2027", january.label(ru))
        assertEquals("January 2027", january.label(en))

        // February 2027 starts on a Monday and has exactly four weeks.
        assertEquals(28, CalendarPeriod.of(CalendarView.MONTH, LocalDate.of(2027, 2, 14)).days.size)
        // March 2025 needs six rows.
        assertEquals(42, CalendarPeriod.of(CalendarView.MONTH, LocalDate.of(2025, 3, 1)).days.size)
    }

    @Test
    fun `neighboring months' days are marked as such`() {
        val january = CalendarPeriod.of(CalendarView.MONTH, today)
        assertFalse(january.isInMainMonth(LocalDate.of(2026, 12, 30)))
        assertTrue(january.isInMainMonth(LocalDate.of(2027, 1, 30)))
        assertTrue(CalendarPeriod.of(CalendarView.WEEK, today).isInMainMonth(LocalDate.of(2026, 12, 30)))
    }

    @Test
    fun `arrows move a week by seven days and a month by one`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        assertEquals(LocalDate.of(2027, 1, 4), week.shift(1).start)
        assertEquals(LocalDate.of(2026, 12, 21), week.shift(-1).start)

        val january31 = CalendarPeriod.of(CalendarView.MONTH, LocalDate.of(2027, 1, 31))
        assertEquals(LocalDate.of(2027, 2, 1), january31.shift(1).anchor)
        assertEquals(LocalDate.of(2026, 12, 1), january31.shift(-1).anchor)
    }

    @Test
    fun `switching from month to week keeps today when the month has it`() {
        val january = CalendarPeriod.of(CalendarView.MONTH, today)
        assertEquals(LocalDate.of(2026, 12, 28), january.switchTo(CalendarView.WEEK, today).start)

        val march = CalendarPeriod.of(CalendarView.MONTH, LocalDate.of(2027, 3, 1))
        // 1 March 2027 is a Monday.
        assertEquals(LocalDate.of(2027, 3, 1), march.switchTo(CalendarView.WEEK, today).start)
    }

    @Test
    fun `switching from week to month picks today's month or the week's main month`() {
        val thisWeek = CalendarPeriod.of(CalendarView.WEEK, today)
        assertEquals(LocalDate.of(2027, 1, 1), thisWeek.switchTo(CalendarView.MONTH, today).anchor)

        // 29 Mar – 4 Apr 2027: mostly March.
        val lateMarch = CalendarPeriod.of(CalendarView.WEEK, LocalDate.of(2027, 3, 30))
        assertEquals(LocalDate.of(2027, 4, 1), lateMarch.switchTo(CalendarView.MONTH, today).anchor)
    }

    @Test
    fun `a period's index survives the round trip and doesn't depend on today`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today)
        val month = CalendarPeriod.of(CalendarView.MONTH, today)
        assertEquals(week, CalendarPeriod.at(CalendarView.WEEK, week.index))
        assertEquals(month, CalendarPeriod.at(CalendarView.MONTH, month.index))
        assertEquals(week.index + 1, week.shift(1).index)
        assertEquals(month.index - 1, month.shift(-1).index)
        assertEquals(0, CalendarPeriod.at(CalendarView.MONTH, 0).index)
        assertTrue(month.index < CalendarPeriod.count(CalendarView.MONTH))
    }

    @Test
    fun `with neighbors covers the previous and next period`() {
        val week = CalendarPeriod.of(CalendarView.WEEK, today).withNeighbors()
        assertEquals(LocalDate.of(2026, 12, 21), week.start)
        assertEquals(LocalDate.of(2027, 1, 10), week.end)

        val january = CalendarPeriod.of(CalendarView.MONTH, today).withNeighbors()
        // December 2026 starts on Tuesday 1 Dec; February 2027 ends on Sunday 28 Feb.
        assertEquals(LocalDate.of(2026, 11, 30), january.start)
        assertEquals(LocalDate.of(2027, 2, 28), january.end)
    }
}
