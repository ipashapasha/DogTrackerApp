package com.example.dogtracker.ui.history

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HistoryListTest {
    private val nails = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28)

    private fun event(id: Long, kind: EventKind, at: String, grams: Int? = null) = Event(
        id = id, dogId = 1, kind = kind, procedureTypeId = if (kind == EventKind.PROCEDURE) 1 else null,
        at = Instant.parse(at), weightGrams = grams, source = EventSource.TAP, createdAt = Instant.parse(at),
    )

    // Newest first, as the DAO returns them.
    private val events = listOf(
        event(5, EventKind.PROCEDURE, "2027-01-01T09:00:00Z"),
        event(4, EventKind.WEIGHT, "2026-12-31T21:00:00Z", grams = 18_600),
        event(3, EventKind.NOTE, "2026-12-31T08:00:00Z"),
        event(2, EventKind.WEIGHT, "2026-12-20T19:00:00Z", grams = 18_500),
        event(1, EventKind.WEIGHT, "2026-11-30T19:00:00Z", grams = 18_400),
    )

    @Test
    fun `records are grouped by local day, newest first`() {
        val days = HistoryList.build(events, listOf(nails), HistoryFilter.ALL, ZoneOffset.UTC)

        assertEquals(
            listOf(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 20), LocalDate.of(2026, 11, 30)),
            days.map { it.date },
        )
        assertEquals(listOf(4L, 3L), days[1].items.map { it.event.id })
        assertEquals(nails, days[0].items.single().type)
    }

    @Test
    fun `the day follows the time zone`() {
        // 21:00 UTC on 31 Dec is already 1 Jan in Tbilisi (UTC+4).
        val days = HistoryList.build(events, listOf(nails), HistoryFilter.ALL, ZoneId.of("Asia/Tbilisi"))
        assertEquals(listOf(5L, 4L), days.first().items.map { it.event.id })
    }

    @Test
    fun `filters keep one kind`() {
        fun ids(filter: HistoryFilter) =
            HistoryList.build(events, listOf(nails), filter, ZoneOffset.UTC).flatMap { day -> day.items.map { it.event.id } }

        assertEquals(listOf(5L), ids(HistoryFilter.PROCEDURES))
        assertEquals(listOf(4L, 2L, 1L), ids(HistoryFilter.WEIGHT))
        assertEquals(listOf(3L), ids(HistoryFilter.NOTES))
    }

    @Test
    fun `weight change is over a month when there is a weight that old, else since the previous one`() {
        val items = HistoryList.build(events, emptyList(), HistoryFilter.WEIGHT, ZoneOffset.UTC).flatMap { it.items }

        assertEquals(WeightChange(200, overMonth = true), items[0].weightChange)
        assertEquals(WeightChange(100, overMonth = false), items[1].weightChange)
        assertNull(items[2].weightChange)
    }

    @Test
    fun `a day is found by its heading, or the nearest earlier one`() {
        val day = { date: LocalDate, records: Int ->
            HistoryDay(date, List(records) { HistoryItem(weightEvent(it.toLong()), date.atTime(9, 0), type = null) })
        }
        // Newest first: 5 Jan (2 records), 3 Jan (1), 1 Jan (3). The header is item 0.
        val days = listOf(day(LocalDate.of(2027, 1, 5), 2), day(LocalDate.of(2027, 1, 3), 1), day(LocalDate.of(2027, 1, 1), 3))

        assertEquals(1, HistoryList.indexOfDay(days, LocalDate.of(2027, 1, 5)))
        assertEquals(4, HistoryList.indexOfDay(days, LocalDate.of(2027, 1, 3)))
        // Nothing on 4 Jan: the next day down the list, 3 Jan.
        assertEquals(4, HistoryList.indexOfDay(days, LocalDate.of(2027, 1, 4)))
        // After the newest day: the top.
        assertEquals(1, HistoryList.indexOfDay(days, LocalDate.of(2027, 1, 9)))
        assertEquals(null, HistoryList.indexOfDay(days, LocalDate.of(2026, 12, 20)))
    }

    private fun weightEvent(id: Long) = Event(
        id = id, dogId = 1, kind = EventKind.WEIGHT, at = Instant.EPOCH, weightGrams = 18_000, source = EventSource.TAP, createdAt = Instant.EPOCH,
    )
}
