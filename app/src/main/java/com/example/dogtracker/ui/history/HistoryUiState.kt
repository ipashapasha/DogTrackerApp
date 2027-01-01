package com.example.dogtracker.ui.history

import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DeletedEvent
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class HistoryFilter { ALL, PROCEDURES, WEIGHT, NOTES }

/** Change against the weight about a month earlier, or against the previous weight when there's none that old. */
data class WeightChange(val grams: Int, val overMonth: Boolean)

data class HistoryItem(
    val event: Event,
    /** Local date-time of the event, in the current time zone. */
    val localAt: LocalDateTime,
    /** Null for weights and notes, or when the procedure type is gone. */
    val type: ProcedureType?,
    val weightChange: WeightChange? = null,
)

data class HistoryDay(val date: LocalDate, val items: List<HistoryItem>)

data class HistoryUiState(
    val today: LocalDate,
    val filter: HistoryFilter = HistoryFilter.ALL,
    val days: List<HistoryDay> = emptyList(),
    /** No records at all, whatever the filter. */
    val noRecords: Boolean = true,
    /** The record open in the edit sheet. */
    val editing: HistoryItem? = null,
    val deleted: DeletedMessage? = null,
)

data class DeletedMessage(val deleted: DeletedEvent, val item: HistoryItem)

object HistoryList {
    /** "About a month" for the weight change: four weeks, so a monthly weigh-in counts. */
    private val MONTH: Duration = Duration.ofDays(28)

    /** [events] newest first, as the DAO returns them. */
    fun build(events: List<Event>, types: List<ProcedureType>, filter: HistoryFilter, zone: ZoneId): List<HistoryDay> {
        val typesById = types.associateBy { it.id }
        val weights = events.filter { it.kind == EventKind.WEIGHT && it.weightGrams != null }.sortedBy { it.at }
        return events
            .filter { filter.matches(it) }
            .map { event ->
                HistoryItem(
                    event = event,
                    localAt = LocalDateTime.ofInstant(event.at, zone),
                    type = event.procedureTypeId?.let(typesById::get),
                    weightChange = if (event.kind == EventKind.WEIGHT) weightChange(event, weights) else null,
                )
            }
            .groupBy { it.localAt.toLocalDate() }
            .map { (date, items) -> HistoryDay(date, items) }
    }

    private fun HistoryFilter.matches(event: Event) = when (this) {
        HistoryFilter.ALL -> true
        HistoryFilter.PROCEDURES -> event.kind == EventKind.PROCEDURE
        HistoryFilter.WEIGHT -> event.kind == EventKind.WEIGHT
        HistoryFilter.NOTES -> event.kind == EventKind.NOTE
    }

    private fun weightChange(event: Event, weightsOldestFirst: List<Event>): WeightChange? {
        val grams = event.weightGrams ?: return null
        val earlier = weightsOldestFirst.filter { it.at < event.at || (it.at == event.at && it.id < event.id) }
        val monthAgo = earlier.lastOrNull { !it.at.isAfter(event.at.minus(MONTH)) }
        val reference = monthAgo ?: earlier.lastOrNull() ?: return null
        return WeightChange(grams - reference.weightGrams!!, overMonth = monthAgo != null)
    }
}
