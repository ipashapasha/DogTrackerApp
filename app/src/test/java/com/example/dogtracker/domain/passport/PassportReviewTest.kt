package com.example.dogtracker.domain.passport

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.TreatmentDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PassportReviewTest {
    private val today = LocalDate.of(2027, 1, 2)
    private val recorded = mapOf(ProcedureKind.VACCINE to setOf(LocalDate.of(2026, 7, 1)))

    private val draft = PassportDraft(
        name = Found("Arhime", Confidence.LOW, 0),
        breed = Found("Австралийская овчарка", Confidence.HIGH, 0),
        birthDate = Found(LocalDate.of(2021, 8, 2), Confidence.LOW, 0),
        chipNumber = Found("643 094 100 012 345", Confidence.HIGH, 1),
        tattooNumber = Found("klm42", Confidence.LOW, 1),
        treatments = listOf(
            TreatmentDraft(ProcedureKind.VACCINE, "Eurican DHPP2 L", null, 2023, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2022, 1, 20), 2022, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac RL", LocalDate.of(2026, 7, 1), 2026, 2),
        ),
    )

    private fun review(dog: Dog = Dog(id = 1)) = PassportReview.from(draft, dog, recorded, today)

    @Test
    fun `a new confident value is applied, handwriting only shown`() {
        val review = review()
        assertTrue(review.field(PassportField.BREED)!!.apply)
        assertTrue(review.field(PassportField.CHIP)!!.apply)
        assertFalse(review.field(PassportField.NAME)!!.apply)
        assertTrue(review.field(PassportField.NAME)!!.needsCheck)
        assertFalse(review.field(PassportField.BIRTH_DATE)!!.apply)
    }

    @Test
    fun `numbers are normalized like in the profile`() {
        val review = review()
        assertEquals("643094100012345", review.field(PassportField.CHIP)!!.value)
        assertEquals("KLM42", review.field(PassportField.TATTOO)!!.value)
        assertEquals("2021-08-02", review.field(PassportField.BIRTH_DATE)!!.value)
    }

    @Test
    fun `a different current value is kept by default, a same one isn't offered`() {
        val review = review(Dog(id = 1, name = "Archie", breed = "Лабрадор", chipNumber = "643094100012345"))

        val breed = review.field(PassportField.BREED)!!
        assertEquals("Лабрадор", breed.current)
        assertFalse(breed.apply)
        // The chip is already this one.
        assertNull(review.field(PassportField.CHIP))
    }

    @Test
    fun `treatments without a date or already recorded start unchecked`() {
        val treatments = review().treatments
        assertEquals(listOf(false, true, false), treatments.map { it.selected })
        assertEquals(listOf(false, false, true), treatments.map { it.alreadyRecorded })
        assertEquals(listOf("Nobivac Rabies"), review().treatmentsToSave.map { it.drug })
    }

    @Test
    fun `editing a field applies it and clears the handwriting mark`() {
        val edited = PassportReviewEdits.editField(review(), PassportField.NAME, "  Archie ")
        val name = edited.field(PassportField.NAME)!!
        assertEquals("Archie", name.value)
        assertTrue(name.apply)
        assertFalse(name.needsCheck)

        val cleared = PassportReviewEdits.editField(edited, PassportField.NAME, " ")
        assertFalse(cleared.field(PassportField.NAME)!!.apply)
        assertFalse(PassportReviewEdits.toggleField(review(), PassportField.BREED).field(PassportField.BREED)!!.apply)
    }

    @Test
    fun `a picked date checks the treatment unless that day is recorded`() {
        val dated = PassportReviewEdits.editTreatment(review(), 0, ProcedureKind.VACCINE, "Eurican DHPPi2-L", LocalDate.of(2023, 5, 4), recorded)
        assertEquals(LocalDate.of(2023, 5, 4), dated.treatments[0].date)
        assertEquals("Eurican DHPPi2-L", dated.treatments[0].drug)
        assertTrue(dated.treatments[0].selected)

        val same = PassportReviewEdits.editTreatment(review(), 0, ProcedureKind.VACCINE, "", LocalDate.of(2026, 7, 1), recorded)
        assertTrue(same.treatments[0].alreadyRecorded)
        assertFalse(same.treatments[0].selected)
        // A blank drug keeps the one that was read.
        assertEquals("Eurican DHPP2 L", same.treatments[0].drug)

        // Another kind isn't recorded on that day.
        val dewormer = PassportReviewEdits.editTreatment(review(), 2, ProcedureKind.DEWORM, "Milbemax", LocalDate.of(2026, 7, 1), recorded)
        assertTrue(dewormer.treatments[2].selected)
    }

    @Test
    fun `nothing to save means save is off`() {
        val review = PassportReview.from(PassportDraft(), Dog(id = 1), emptyMap(), today)
        assertTrue(review.isEmpty)
        assertFalse(review.canSave)
        val unchecked = review().let { r -> r.fields.fold(r) { acc, f -> if (f.apply) PassportReviewEdits.toggleField(acc, f.field) else acc } }
            .let { r -> PassportReviewEdits.toggleTreatment(r, 1) }
        assertFalse(unchecked.canSave)
    }
}
