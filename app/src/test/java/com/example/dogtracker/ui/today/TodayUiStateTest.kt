package com.example.dogtracker.ui.today

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class TodayUiStateTest {
    private val today = LocalDate.of(2027, 1, 1) // Friday

    @Test
    fun `sections split at today and at seven days`() {
        val sections = DueSections.from(
            listOf(
                due(1, today.minusDays(1)),
                due(2, today),
                due(3, today.plusDays(6)),
                due(4, today.plusDays(7)),
                due(5, null),
            ),
            today,
        )

        assertEquals(listOf(1L), sections.overdue.map { it.item.procedureType.id })
        assertEquals(listOf(2L, 3L), sections.thisWeek.map { it.item.procedureType.id })
        assertEquals(listOf(4L), sections.later.map { it.item.procedureType.id })
        assertEquals(listOf(5L), sections.neverDone.map { it.item.procedureType.id })
    }

    @Test
    fun `this week is rolling, not the calendar week`() {
        // Friday 1 Jan -> Tuesday 5 Jan is "this week" (as on the mockup), although a new calendar week starts Monday.
        val sections = DueSections.from(listOf(due(1, LocalDate.of(2027, 1, 5))), today)
        assertEquals(4L, sections.thisWeek.single().daysUntil)
    }

    @Test
    fun `header is hidden for an unnamed dog`() {
        assertNull(DogHeader.from(Dog(id = 1, name = "  "), latestWeight = null, today = today))
    }

    @Test
    fun `header shows age in years and latest weight`() {
        val header = DogHeader.from(
            Dog(id = 1, name = "Арчи", breed = "бордер-колли", birthDate = LocalDate.of(2023, 3, 1)),
            latestWeight = weight(18_400),
            today = today,
        )!!

        assertEquals("Арчи", header.name)
        assertEquals("бордер-колли", header.breed)
        assertEquals(3, header.ageYears)
        assertNull(header.ageMonths)
        assertEquals(18_400, header.weightGrams)
    }

    @Test
    fun `puppy age is in months`() {
        val header = DogHeader.from(
            Dog(id = 1, name = "Бим", birthDate = LocalDate.of(2026, 7, 15)),
            latestWeight = null,
            today = today,
        )!!

        assertNull(header.ageYears)
        assertEquals(5, header.ageMonths)
        assertNull(header.breed)
        assertNull(header.weightGrams)
    }

    @Test
    fun `birth date in the future is ignored`() {
        val header = DogHeader.from(Dog(id = 1, name = "Бим", birthDate = today.plusDays(3)), null, today)!!
        assertNull(header.ageYears)
        assertNull(header.ageMonths)
    }

    private fun due(id: Long, date: LocalDate?) = DueItem(
        procedureType = ProcedureType(id = id, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21),
        dueDate = date,
        lastDoneOn = null,
        isPlanned = false,
    )

    private fun weight(grams: Int) = Event(
        dogId = 1,
        kind = EventKind.WEIGHT,
        at = Instant.parse("2026-12-20T10:00:00Z"),
        weightGrams = grams,
        source = EventSource.VOICE,
        createdAt = Instant.parse("2026-12-20T10:00:00Z"),
    )
}
