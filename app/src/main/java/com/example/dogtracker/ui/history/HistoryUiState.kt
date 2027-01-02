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
) {
    /** A procedure described by its drug: medications and vaccinations (and ones whose type is gone). */
    val showsDrug: Boolean
        get() = event.kind == EventKind.PROCEDURE && type?.category?.takesDrug != false

    /**
     * The text under the title: a note record's text, or a grooming procedure's note. Older grooming
     * records may have their remark saved as a drug, so that counts too.
     */
    val noteText: String?
        get() = when {
            event.kind == EventKind.NOTE -> event.note
            event.kind == EventKind.PROCEDURE && !showsDrug -> event.note ?: event.drug
            else -> null
        }
}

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
    /**
     * The list position (after the header) of [date]'s day heading, or of the nearest earlier day
     * when nothing was recorded that day; null when there's nothing that early. Days go newest first,
     * each a heading plus its records.
     */
    fun indexOfDay(days: List<HistoryDay>, date: LocalDate): Int? {
        var index = 1
        for (day in days) {
            if (!day.date.isAfter(date)) return index
            index += 1 + day.items.size
        }
        return null
    }

    /** "About a month" for the weight change: four weeks, so a monthly weigh-in counts. */
    private val MONTH: Duration = Duration.ofDays(28)

    /** [events] newest first, as the DAO returns them. */
    fun build(events: List<Event>, types: List<ProcedureType>, filter: HistoryFilter, zone: ZoneId): List<HistoryDay> {
        val typesById = types.associateBy { it.id }
        val changes = if (filter == HistoryFilter.ALL || filter == HistoryFilter.WEIGHT) weightChanges(events) else emptyMap()
        return events
            .filter { filter.matches(it) }
            .map { event ->
                HistoryItem(
                    event = event,
                    localAt = LocalDateTime.ofInstant(event.at, zone),
                    type = event.procedureTypeId?.let(typesById::get),
                    weightChange = changes[event.id],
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

    /**
     * Weight change per weight event id, in one pass over the weights oldest first: a second
     * index trails behind to the last weight at least [MONTH] older.
     */
    fun weightChanges(events: List<Event>): Map<Long, WeightChange> {
        val weights = events
            .filter { it.kind == EventKind.WEIGHT && it.weightGrams != null }
            .sortedWith(compareBy<Event> { it.at }.thenBy { it.id })
        val changes = HashMap<Long, WeightChange>(weights.size)
        var monthAgo = -1
        weights.forEachIndexed { i, event ->
            val cutoff = event.at.minus(MONTH)
            while (monthAgo + 1 < i && !weights[monthAgo + 1].at.isAfter(cutoff)) monthAgo++
            val reference = if (monthAgo >= 0) weights[monthAgo] else weights.getOrNull(i - 1) ?: return@forEachIndexed
            changes[event.id] = WeightChange(event.weightGrams!! - reference.weightGrams!!, overMonth = monthAgo >= 0)
        }
        return changes
    }

    /** The change for the latest of [weightsOldestFirst], for the Dog tab. */
    fun latestWeightChange(weightsOldestFirst: List<Event>): WeightChange? =
        weightsOldestFirst.lastOrNull()?.let { weightChanges(weightsOldestFirst)[it.id] }
}
