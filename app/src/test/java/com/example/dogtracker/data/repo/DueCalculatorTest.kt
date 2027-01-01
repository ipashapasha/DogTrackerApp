package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.LastProcedureEvent
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DueCalculatorTest {
    private val zone = ZoneId.of("Asia/Tbilisi")

    private val fleaTick = procedure(1, BuiltInProcedure.FLEA_TICK)
    private val deworm = procedure(2, BuiltInProcedure.DEWORM)
    private val bath = procedure(3, BuiltInProcedure.BATH)

    @Test
    fun `due date is last event plus interval`() {
        val items = DueCalculator.calculate(
            types = listOf(fleaTick),
            lastEvents = listOf(lastEvent(fleaTick.id, LocalDateTime.of(2026, 12, 1, 10, 0))),
            openPlans = emptyList(),
            zone = zone,
        )

        val item = items.single()
        assertEquals(LocalDate.of(2026, 12, 31), item.dueDate)
        assertEquals(LocalDate.of(2026, 12, 1), item.lastDoneOn)
        assertFalse(item.isPlanned)
    }

    @Test
    fun `open plan wins over interval`() {
        val items = DueCalculator.calculate(
            types = listOf(fleaTick),
            lastEvents = listOf(lastEvent(fleaTick.id, LocalDateTime.of(2026, 12, 1, 10, 0))),
            openPlans = listOf(plan(fleaTick.id, LocalDate.of(2027, 3, 14))),
            zone = zone,
        )

        val item = items.single()
        assertEquals(LocalDate.of(2027, 3, 14), item.dueDate)
        assertTrue(item.isPlanned)
    }

    @Test
    fun `earliest of several open plans is used`() {
        val items = DueCalculator.calculate(
            types = listOf(fleaTick),
            lastEvents = emptyList(),
            openPlans = listOf(
                plan(fleaTick.id, LocalDate.of(2027, 5, 1)),
                plan(fleaTick.id, LocalDate.of(2027, 2, 1)),
            ),
            zone = zone,
        )

        assertEquals(LocalDate.of(2027, 2, 1), items.single().dueDate)
    }

    @Test
    fun `never done and not planned has no due date`() {
        val item = DueCalculator.calculate(listOf(bath), emptyList(), emptyList(), zone).single()

        assertNull(item.dueDate)
        assertNull(item.lastDoneOn)
        assertFalse(item.isPlanned)
    }

    @Test
    fun `event date uses the local time zone`() {
        // 00:30 on Dec 2 in Tbilisi (UTC+4) is still Dec 1 in UTC: the local date must win.
        val lateEvening = LocalDateTime.of(2026, 12, 1, 23, 30)
        val afterMidnight = LocalDateTime.of(2026, 12, 2, 0, 30)

        val evening = DueCalculator.calculate(
            listOf(fleaTick), listOf(lastEvent(fleaTick.id, lateEvening)), emptyList(), zone
        ).single()
        val night = DueCalculator.calculate(
            listOf(fleaTick), listOf(lastEvent(fleaTick.id, afterMidnight)), emptyList(), zone
        ).single()

        assertEquals(LocalDate.of(2026, 12, 1), evening.lastDoneOn)
        assertEquals(LocalDate.of(2026, 12, 2), night.lastDoneOn)
    }

    @Test
    fun `sorted by due date with never done last`() {
        val items = DueCalculator.calculate(
            types = listOf(bath, deworm, fleaTick),
            lastEvents = listOf(
                lastEvent(fleaTick.id, LocalDateTime.of(2026, 12, 1, 10, 0)), // due 2026-12-31
                lastEvent(deworm.id, LocalDateTime.of(2026, 10, 1, 10, 0)), // due 2026-12-30
            ),
            openPlans = emptyList(),
            zone = zone,
        )

        assertEquals(listOf(deworm.id, fleaTick.id, bath.id), items.map { it.procedureType.id })
    }

    private fun procedure(id: Long, builtIn: BuiltInProcedure) = ProcedureType(
        id = id,
        dogId = 1,
        builtIn = builtIn,
        intervalDays = builtIn.defaultIntervalDays,
    )

    private fun lastEvent(typeId: Long, at: LocalDateTime) =
        LastProcedureEvent(typeId, at.atZone(zone).toInstant())

    private fun plan(typeId: Long, dueDate: LocalDate) =
        Plan(dogId = 1, procedureTypeId = typeId, dueDate = dueDate)
}
