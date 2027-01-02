package com.example.dogtracker.domain.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class CalendarView { WEEK, MONTH }

/**
 * The days a calendar view shows. [anchor] identifies the period: the Monday of a week, the 1st of a month.
 * A month period runs from the Monday on or before the 1st to the Sunday on or after the last day,
 * so it has only the rows it needs (4 to 6).
 */
data class CalendarPeriod(
    val view: CalendarView,
    val start: LocalDate,
    val end: LocalDate,
    val anchor: LocalDate,
) {
    val days: List<LocalDate>
        get() = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()

    operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)

    /** A month view also shows the ends of the neighboring months; those days are dimmed. */
    fun isInMainMonth(date: LocalDate) = view == CalendarView.WEEK || date.month == anchor.month

    /** The position among all periods of this view, counted from the first one in 1970 (a pager page). */
    val index: Int
        get() = when (view) {
            CalendarView.WEEK -> ChronoUnit.WEEKS.between(FIRST_MONDAY, anchor).toInt()
            CalendarView.MONTH -> ChronoUnit.MONTHS.between(FIRST_MONDAY.withDayOfMonth(1), anchor).toInt()
        }

    companion object {
        /** Indexes count from here rather than from today, so a period keeps its page when the day changes. */
        private val FIRST_MONDAY: LocalDate = LocalDate.of(1970, 1, 5)
        private val LAST_DAY: LocalDate = LocalDate.of(2100, 12, 31)

        /** The period of [view] at [index]; the inverse of [CalendarPeriod.index]. */
        fun at(view: CalendarView, index: Int): CalendarPeriod = of(view, FIRST_MONDAY).shift(index)

        /** How many periods of [view] there are, up to the end of 2100. */
        fun count(view: CalendarView): Int = of(view, LAST_DAY).index + 1

        /** The period of [view] that contains [date]. Weeks start on Monday. */
        fun of(view: CalendarView, date: LocalDate): CalendarPeriod = when (view) {
            CalendarView.WEEK -> {
                val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                CalendarPeriod(view, monday, monday.plusDays(6), monday)
            }
            CalendarView.MONTH -> {
                val first = date.withDayOfMonth(1)
                CalendarPeriod(
                    view = view,
                    start = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                    end = first.with(TemporalAdjusters.lastDayOfMonth()).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)),
                    anchor = first,
                )
            }
        }
    }
}

/** Week ±7 days, month ±1 month (from the 1st, so 31 Jan + 1 is February, not March). */
fun CalendarPeriod.shift(steps: Int): CalendarPeriod = when (view) {
    CalendarView.WEEK -> CalendarPeriod.of(view, anchor.plusWeeks(steps.toLong()))
    CalendarView.MONTH -> CalendarPeriod.of(view, anchor.plusMonths(steps.toLong()))
}

/** This period widened by a period on each side, so a neighbor's marks are ready while swiping to it. */
fun CalendarPeriod.withNeighbors(): CalendarPeriod = copy(start = shift(-1).start, end = shift(1).end)

/**
 * Month → week: the week with today if this month has it, else the week with the 1st.
 * Week → month: today's month if the week has today, else the month most of the week falls in.
 */
fun CalendarPeriod.switchTo(view: CalendarView, today: LocalDate): CalendarPeriod = when {
    view == this.view -> this
    view == CalendarView.WEEK -> CalendarPeriod.of(view, if (today.month == anchor.month && today.year == anchor.year) today else anchor)
    else -> CalendarPeriod.of(view, if (today in this) today else start.plusDays(3))
}

/** "28 дек – 3 янв", "4–10 янв", "Январь 2027"; English "Dec 28 – Jan 3", "Jan 4–10", "January 2027". */
fun CalendarPeriod.label(locale: Locale): String {
    val russian = locale.language == "ru"
    fun format(pattern: String, date: LocalDate) = DateTimeFormatter.ofPattern(pattern, locale).format(date)
        // Russian short months end with a dot ("янв."); the design shows them without.
        .replace(".", "")
    return when (view) {
        CalendarView.MONTH -> format("LLLL yyyy", anchor).replaceFirstChar { it.titlecase(locale) }
        CalendarView.WEEK -> when {
            start.month == end.month && russian -> "${start.dayOfMonth}–${format("d MMM", end)}"
            start.month == end.month -> "${format("MMM d", start)}–${end.dayOfMonth}"
            russian -> "${format("d MMM", start)} – ${format("d MMM", end)}"
            else -> "${format("MMM d", start)} – ${format("MMM d", end)}"
        }
    }
}
