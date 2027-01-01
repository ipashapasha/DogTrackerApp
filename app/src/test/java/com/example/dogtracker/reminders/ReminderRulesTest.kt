package com.example.dogtracker.reminders

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderRulesTest {
    private val tbilisi = ZoneId.of("Asia/Tbilisi")
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `before ten runs the same morning`() {
        val now = LocalDateTime.of(2027, 1, 1, 7, 30).atZone(tbilisi)
        assertEquals(Duration.ofMinutes(150), delayUntilNextRun(now))
    }

    @Test
    fun `at or after ten runs the next morning`() {
        assertEquals(Duration.ofHours(24), delayUntilNextRun(LocalDateTime.of(2027, 1, 1, 10, 0).atZone(tbilisi)))
        assertEquals(Duration.ofHours(19), delayUntilNextRun(LocalDateTime.of(2027, 1, 1, 15, 0).atZone(tbilisi)))
    }

    @Test
    fun `spring forward night is one hour shorter`() {
        // Berlin switches to summer time on 28 Mar 2027 at 02:00 -> 03:00.
        val now = LocalDateTime.of(2027, 3, 27, 12, 0).atZone(berlin)
        assertEquals(Duration.ofHours(21), delayUntilNextRun(now))
    }

    @Test
    fun `fall back night is one hour longer`() {
        // Berlin switches back on 31 Oct 2027 at 03:00 -> 02:00.
        val now = LocalDateTime.of(2027, 10, 30, 12, 0).atZone(berlin)
        assertEquals(Duration.ofHours(23), delayUntilNextRun(now))
    }

    @Test
    fun `due today and overdue are reminded, future and never done are not`() {
        val today = LocalDate.of(2027, 1, 10)
        val selected = ReminderSelector.select(
            listOf(
                due(1, today.minusDays(3)),
                due(2, today),
                due(3, today.plusDays(1)),
                due(4, null),
            ),
            today,
            tbilisi,
        )
        assertEquals(listOf(1L, 2L), selected.map { it.procedureType.id })
    }

    @Test
    fun `at most once per local day`() {
        val today = LocalDate.of(2027, 1, 10)
        val remindedThisMorning = LocalDateTime.of(2027, 1, 10, 10, 5).atZone(tbilisi).toInstant()
        val remindedYesterday = LocalDateTime.of(2027, 1, 9, 10, 5).atZone(tbilisi).toInstant()
        val items = listOf(
            due(1, today.minusDays(1), lastReminderAt = remindedThisMorning),
            due(2, today.minusDays(1), lastReminderAt = remindedYesterday),
        )

        assertEquals(listOf(2L), ReminderSelector.select(items, today, tbilisi).map { it.procedureType.id })
        assertEquals(
            listOf(1L, 2L),
            ReminderSelector.select(items, today, tbilisi, ignoreAlreadyReminded = true).map { it.procedureType.id },
        )
    }

    private fun due(id: Long, date: LocalDate?, lastReminderAt: Instant? = null) = DueItem(
        procedureType = ProcedureType(
            id = id,
            dogId = 1,
            builtIn = BuiltInProcedure.FLEA_TICK,
            intervalDays = 30,
            lastReminderAt = lastReminderAt,
        ),
        dueDate = date,
        lastDoneOn = null,
        isPlanned = false,
    )
}
