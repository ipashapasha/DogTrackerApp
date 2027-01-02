package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ScheduleRepositoryTest {
    private val daos = FakeDaos()
    private val repository = ScheduleRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC }

    @Test
    fun `keywords are the name's words without short ones`() {
        assertEquals(listOf("чистка", "ушей", "клещей"), ScheduleRepository.keywordsFor("Чистка ушей от клещей"))
        assertEquals(listOf("ear", "cleaning"), ScheduleRepository.keywordsFor("Ear-cleaning, 2x"))
        assertTrue(ScheduleRepository.keywordsFor("  ").isEmpty())
    }

    @Test
    fun `a custom procedure is trimmed, gets keywords and defaults to care`() = runTest {
        val id = repository.addCustomProcedure("  Чистка ушей ", 14)

        val type = daos.types.value.single { it.id == id }
        assertEquals("Чистка ушей", type.name)
        assertEquals(listOf("чистка", "ушей"), type.keywords)
        assertEquals(14, type.intervalDays)
        assertEquals(CareCategory.CARE, type.category)
        assertEquals(daos.dogs.value.single().id, type.dogId)

        val pills = repository.addCustomProcedure("Таблетки для сердца", 1, CareCategory.MEDS)
        assertEquals(CareCategory.MEDS, daos.types.value.single { it.id == pills }.category)
    }

    @Test
    fun `a plan sets the due date of a procedure never done`() = runTest {
        val dogId = DogRepository(daos.dogDao).currentDogId()
        daos.types.value = listOf(ProcedureType(id = 1, dogId = dogId, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365))
        assertEquals(null, repository.observeDueItems().first().single().dueDate)

        repository.addPlan(1, LocalDate.of(2027, 3, 14))

        val item = repository.observeDueItems().first().single()
        assertEquals(LocalDate.of(2027, 3, 14), item.dueDate)
        assertTrue(item.isPlanned)
    }

    @Test
    fun `marking reminded stores the time on each procedure`() = runTest {
        val dogId = DogRepository(daos.dogDao).currentDogId()
        daos.types.value = listOf(
            ProcedureType(id = 1, dogId = dogId, builtIn = BuiltInProcedure.NAILS, intervalDays = 28),
            ProcedureType(id = 2, dogId = dogId, builtIn = BuiltInProcedure.BATH, intervalDays = 21),
        )
        val at = Instant.parse("2027-01-01T10:00:00Z")

        repository.markReminded(listOf(2), at)

        assertEquals(listOf(null, at), daos.types.value.sortedBy { it.id }.map { it.lastReminderAt })
    }
}
