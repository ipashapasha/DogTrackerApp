package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.domain.passport.PassportReviewEdits
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.TreatmentDraft
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class PassportImportRepositoryTest {
    private val now = Instant.parse("2027-01-02T12:00:00Z")
    private val today = LocalDate.of(2027, 1, 2)
    private val daos = FakeDaos()
    private val repository = PassportImportRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC })

    private val vaccineId = 3L
    private val dewormId = 2L

    @Before
    fun setUp() {
        daos.dogs.value = listOf(Dog(id = 1, name = "Archie", breed = "Лабрадор"))
        daos.types.value = BuiltInProcedure.entries.mapIndexed { i, kind ->
            ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
        }
        // A vaccination already recorded on 1 Jul 2026, and a plan for the next one.
        daos.events.value = listOf(
            Event(
                id = 50, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = vaccineId, at = Instant.parse("2026-07-01T10:00:00Z"),
                source = EventSource.TAP, createdAt = now,
            ),
        )
        daos.plans.value = listOf(Plan(id = 7, dogId = 1, procedureTypeId = vaccineId, dueDate = LocalDate.of(2027, 7, 1)))
    }

    private val draft = PassportDraft(
        name = Found("Arhime", Confidence.LOW, 0),
        breed = Found("Австралийская овчарка", Confidence.HIGH, 0),
        chipNumber = Found("643094100012345", Confidence.HIGH, 1),
        treatments = listOf(
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2022, 1, 20), 2022, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac RL", LocalDate.of(2026, 7, 1), 2026, 2),
            TreatmentDraft(ProcedureKind.DEWORM, "Milbemax", null, 2025, 3),
        ),
    )

    @Test
    fun `the review knows what the profile has and what's recorded`() = runTest {
        val review = repository.review(draft, today)
        assertEquals("Лабрадор", review.field(PassportField.BREED)!!.current)
        assertEquals(listOf(false, true, false), review.treatments.map { it.alreadyRecorded })
    }

    @Test
    fun `the checked fields and dated treatments are saved together`() = runTest {
        var review = repository.review(draft, today)
        review = PassportReviewEdits.toggleField(review, PassportField.BREED)
        review = PassportReviewEdits.editTreatment(review, 2, ProcedureKind.DEWORM, "Milbemax", LocalDate.of(2025, 3, 10), repository.recorded())

        val import = repository.import(review)

        val dog = daos.dogs.value.single()
        assertEquals("Австралийская овчарка", dog.breed)
        assertEquals("643094100012345", dog.chipNumber)
        // The handwritten name wasn't confirmed.
        assertEquals("Archie", dog.name)

        val added = daos.events.value.filter { it.id in import.eventIds }
        assertEquals(listOf(vaccineId, dewormId), added.map { it.procedureTypeId })
        assertEquals(listOf("Nobivac Rabies", "Milbemax"), added.map { it.drug })
        assertTrue(added.all { it.source == EventSource.SCAN })
        assertEquals(Instant.parse("2022-01-20T12:00:00Z"), added[0].at)
        assertTrue(import.profileChanged)
    }

    @Test
    fun `an old vaccination from the passport doesn't close the plan for the next one`() = runTest {
        repository.import(repository.review(draft, today))
        assertNull(daos.plans.value.single().doneEventId)
    }

    @Test
    fun `undo removes the records and restores the profile`() = runTest {
        val before = daos.dogs.value.single()
        val import = repository.import(repository.review(draft, today))

        repository.undo(import)

        assertEquals(before, daos.dogs.value.single())
        assertEquals(listOf(50L), daos.events.value.map { it.id })
    }

    @Test
    fun `only treatments leave the profile as it was`() = runTest {
        var review = repository.review(draft, today)
        review.fields.filter { it.apply }.forEach { review = PassportReviewEdits.toggleField(review, it.field) }

        val import = repository.import(review)

        assertFalse(import.profileChanged)
        assertEquals(1, import.eventIds.size)
        assertEquals("Лабрадор", daos.dogs.value.single().breed)
    }
}
