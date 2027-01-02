package com.example.dogtracker.domain.calendar

import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.data.repo.DueItem
import java.time.LocalDate
import java.time.ZoneId

enum class MarkStatus { OVERDUE, DONE, PLANNED }

/** One mark under a calendar day, drawn as the procedure's [emoji]. [typeId] is null for weight records. */
data class DayMark(
    val typeId: Long?,
    val category: CareCategory,
    val status: MarkStatus,
    val emoji: String = category.emoji,
)

/** At most this many marks are drawn under a day (the TalkBack description names them all). */
const val MAX_MARKS_PER_DAY = 3

object DayMarks {
    /**
     * Marks for the days of [period]:
     * - done: every procedure or weight record on its day;
     * - overdue: a due date before [today] with nothing recorded since;
     * - planned: a due date from today on, then every interval after it inside the period, plus open plans.
     * Notes aren't shown, nor procedures that were never done and aren't planned.
     * Per day: overdue first, then done, then planned, without repeating the same procedure and status.
     */
    fun build(
        period: CalendarPeriod,
        today: LocalDate,
        events: List<Event>,
        types: List<ProcedureType>,
        dueItems: List<DueItem>,
        openPlans: List<Plan>,
        zone: ZoneId,
    ): Map<LocalDate, List<DayMark>> {
        val typesById = types.associateBy { it.id }
        val marks = mutableListOf<Pair<LocalDate, DayMark>>()

        events.forEach { event ->
            val date = event.at.atZone(zone).toLocalDate()
            if (date !in period) return@forEach
            when (event.kind) {
                EventKind.PROCEDURE -> event.procedureTypeId?.let(typesById::get)?.let { type ->
                    marks += date to DayMark(type.id, type.category, MarkStatus.DONE, type.displayEmoji)
                }
                EventKind.WEIGHT -> marks += date to DayMark(null, CareCategory.WEIGHT, MarkStatus.DONE)
                EventKind.NOTE -> Unit
            }
        }

        dueItems.forEach { item ->
            val due = item.dueDate ?: return@forEach
            val type = item.procedureType
            if (due.isBefore(today)) {
                if (due in period) marks += due to DayMark(type.id, type.category, MarkStatus.OVERDUE, type.displayEmoji)
            } else {
                var date = due
                while (!date.isAfter(period.end)) {
                    if (date in period) marks += date to DayMark(type.id, type.category, MarkStatus.PLANNED, type.displayEmoji)
                    date = date.plusDays(type.intervalDays.coerceAtLeast(1).toLong())
                }
            }
        }

        // The earliest open plan is already the due date above; later plans of the same type show too.
        openPlans.forEach { plan ->
            val type = typesById[plan.procedureTypeId] ?: return@forEach
            if (plan.dueDate in period && !plan.dueDate.isBefore(today)) {
                marks += plan.dueDate to DayMark(type.id, type.category, MarkStatus.PLANNED, type.displayEmoji)
            }
        }

        return marks
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, dayMarks) ->
                dayMarks
                    .distinct()
                    .sortedWith(compareBy<DayMark> { it.status.ordinal }.thenBy { it.category.ordinal })
            }
    }
}
