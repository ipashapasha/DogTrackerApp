package com.example.dogtracker.domain.widget

import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MarkStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** What the 2×2 widget shows, by priority: something overdue, then due today, then the next one. */
sealed interface NextEvent {
    /** The longest overdue procedure; [days] is at least 1. */
    data class Overdue(val item: DueItem, val days: Long) : NextEvent

    data class Today(val item: DueItem) : NextEvent

    /** The nearest procedure ahead; [days] is at least 1 (1 = tomorrow). */
    data class Upcoming(val item: DueItem, val days: Long) : NextEvent

    /** Nothing due or planned: the widget invites to say what was done. */
    data object Nothing : NextEvent

    companion object {
        /** Procedures never done and not planned have no due date and are left out. Ties go to the first procedure. */
        fun from(items: List<DueItem>, today: LocalDate): NextEvent {
            val dated = items.filter { it.dueDate != null }.sortedWith(compareBy({ it.dueDate }, { it.procedureType.id }))
            dated.firstOrNull { it.dueDate!!.isBefore(today) }?.let { return Overdue(it, ChronoUnit.DAYS.between(it.dueDate, today)) }
            dated.firstOrNull { it.dueDate == today }?.let { return Today(it) }
            dated.firstOrNull { it.dueDate!!.isAfter(today) }?.let { return Upcoming(it, ChronoUnit.DAYS.between(today, it.dueDate)) }
            return Nothing
        }
    }
}

/** A day of the 4×2 widget's calendar. */
data class WidgetDay(
    val date: LocalDate,
    /** False for days of the neighboring month: they're dimmed. */
    val inMonth: Boolean,
    val isToday: Boolean,
    /** The one mark shown: overdue over planned over done; null = nothing that day. */
    val mark: MarkStatus?,
    /** Everything that day, for TalkBack ("5 января, запланировано: груминг"). */
    val marks: List<DayMark>,
)

/** The 4×2 widget's calendar: this week and the next, from Monday, titled with today's month. */
data class TwoWeeks(val month: YearMonth, val days: List<WidgetDay>) {
    val weeks: List<List<WidgetDay>> get() = days.chunked(DAYS_IN_WEEK)

    companion object {
        private const val DAYS_IN_WEEK = 7
        private const val WEEKS = 2

        /** The days the widget covers: Monday of this week through Sunday of the next. */
        fun period(today: LocalDate): CalendarPeriod {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return CalendarPeriod(CalendarView.WEEK, monday, monday.plusDays(WEEKS * DAYS_IN_WEEK - 1L), monday)
        }

        /** [marks] as the app's calendar builds them for [period]. */
        fun build(today: LocalDate, marks: Map<LocalDate, List<DayMark>>): TwoWeeks {
            val month = YearMonth.from(today)
            return TwoWeeks(
                month = month,
                days = period(today).days.map { date ->
                    val day = marks[date].orEmpty()
                    WidgetDay(
                        date = date,
                        inMonth = YearMonth.from(date) == month,
                        isToday = date == today,
                        mark = strongest(day),
                        marks = day,
                    )
                },
            )
        }

        private val priority = listOf(MarkStatus.OVERDUE, MarkStatus.PLANNED, MarkStatus.DONE)

        private fun strongest(marks: List<DayMark>): MarkStatus? = priority.firstOrNull { status -> marks.any { it.status == status } }
    }
}
