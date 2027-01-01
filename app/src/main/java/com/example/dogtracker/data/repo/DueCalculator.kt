package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.LastProcedureEvent
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import java.time.LocalDate
import java.time.ZoneId

data class DueItem(
    val procedureType: ProcedureType,
    /** Null when the procedure was never done and isn't planned. */
    val dueDate: LocalDate?,
    val lastDoneOn: LocalDate?,
    /** True when [dueDate] comes from an explicit plan rather than the interval. */
    val isPlanned: Boolean,
)

/**
 * The next due date is never stored. Per procedure type it is, in order of priority:
 * the earliest open plan, else the last event + intervalDays, else "never done yet".
 */
object DueCalculator {
    fun calculate(
        types: List<ProcedureType>,
        lastEvents: List<LastProcedureEvent>,
        openPlans: List<Plan>,
        zone: ZoneId,
    ): List<DueItem> {
        val lastDoneByType = lastEvents.associate {
            it.procedureTypeId to it.lastAt.atZone(zone).toLocalDate()
        }
        val planByType = openPlans
            .groupBy { it.procedureTypeId }
            .mapValues { (_, plans) -> plans.minOf { it.dueDate } }

        return types
            .map { type ->
                val lastDone = lastDoneByType[type.id]
                val planned = planByType[type.id]
                DueItem(
                    procedureType = type,
                    dueDate = planned ?: lastDone?.plusDays(type.intervalDays.toLong()),
                    lastDoneOn = lastDone,
                    isPlanned = planned != null,
                )
            }
            .sortedWith(compareBy(nullsLast()) { it: DueItem -> it.dueDate }.thenBy { it.procedureType.id })
    }
}
