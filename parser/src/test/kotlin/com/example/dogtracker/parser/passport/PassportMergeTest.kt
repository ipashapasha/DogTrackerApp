package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PassportMergeTest {
    private val ocr = PassportDraft(
        name = Found("Arhime", Confidence.LOW, 0),
        breed = Found("Австралийская овчарка", Confidence.HIGH, 0),
        chipNumber = Found("643094100012345", Confidence.HIGH, 1),
        tattooNumber = Found("KLM42", Confidence.LOW, 1),
        treatments = listOf(
            TreatmentDraft(ProcedureKind.VACCINE, "Eurican DHPP2 L", null, null, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2022, 1, 20), 2022, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", null, 2023, 2),
        ),
    )

    private val ai = PassportDraft(
        name = Found("Арчи", Confidence.MEDIUM, 0),
        breed = Found("австралийская овчарка", Confidence.MEDIUM, 0),
        birthDate = Found(LocalDate.of(2021, 8, 2), Confidence.MEDIUM, 0),
        chipNumber = Found("643094100012340", Confidence.MEDIUM, 1),
        tattooNumber = Found("КЛМ 42", Confidence.MEDIUM, 1),
        treatments = listOf(
            TreatmentDraft(ProcedureKind.VACCINE, "Eurican", LocalDate.of(2021, 10, 5), 2021, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2022, 1, 20), 2022, 2),
            TreatmentDraft(ProcedureKind.VACCINE, "NOBIVAC", LocalDate.of(2023, 1, 18), 2023, 2),
            TreatmentDraft(ProcedureKind.DEWORM, "Мильбемакс", LocalDate.of(2026, 11, 3), 2026, 3),
        ),
    )

    @Test
    fun `handwriting comes from the model, print and the barcode from OCR`() {
        val merged = PassportMerge.merge(ocr, ai)
        assertEquals(Found("Арчи", Confidence.MEDIUM, 0), merged.name)
        assertEquals(LocalDate.of(2021, 8, 2), merged.birthDate?.value)
        assertEquals("КЛМ 42", merged.tattooNumber?.value)
        // The barcode and the listed breed are surer than the model.
        assertEquals("643094100012345", merged.chipNumber?.value)
        assertEquals(Found("Австралийская овчарка", Confidence.HIGH, 0), merged.breed)
    }

    @Test
    fun `the model dates what OCR couldn't, matching the product and the year read`() {
        val merged = PassportMerge.merge(ocr, ai).treatments
        assertEquals(LocalDate.of(2021, 10, 5), merged[0].date)
        assertEquals("Eurican DHPP2 L", merged[0].drug)
        assertEquals(LocalDate.of(2022, 1, 20), merged[1].date)
        // "2023" was legible to OCR; the model's 18 Jan 2023 fits it.
        assertEquals(LocalDate.of(2023, 1, 18), merged[2].date)
    }

    @Test
    fun `what only the model found is added, what both found is kept once`() {
        val merged = PassportMerge.merge(ocr, ai).treatments
        assertEquals(4, merged.size)
        assertEquals(TreatmentDraft(ProcedureKind.DEWORM, "Мильбемакс", LocalDate.of(2026, 11, 3), 2026, 3), merged[3])
    }

    @Test
    fun `a date from another year than OCR read isn't used`() {
        val onlyYear = ocr.copy(treatments = listOf(TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", null, 2024, 2)))
        val other = ai.copy(treatments = listOf(TreatmentDraft(ProcedureKind.VACCINE, "Nobivac", LocalDate.of(2023, 1, 18), 2023, 2)))
        val merged = PassportMerge.merge(onlyYear, other).treatments
        assertEquals(null, merged[0].date)
        // Kept as its own entry for the review to sort out.
        assertEquals(2, merged.size)
    }

    @Test
    fun `without the model the OCR result is unchanged, and the other way round`() {
        assertEquals(ocr, PassportMerge.merge(ocr, PassportDraft()))
        assertEquals(ai.copy(breed = ai.breed, chipNumber = ai.chipNumber), PassportMerge.merge(PassportDraft(), ai))
    }

    @Test
    fun `pages read one by one combine into one draft`() {
        val first = PassportDraft(name = Found("Арчи", Confidence.MEDIUM, 0))
        val second = PassportDraft(
            name = Found("Nobivac", Confidence.MEDIUM, 1),
            chipNumber = Found("643094100012345", Confidence.MEDIUM, 1),
            treatments = listOf(TreatmentDraft(ProcedureKind.VACCINE, "Nobivac", LocalDate.of(2023, 1, 18), 2023, 1)),
        )
        // The same page photographed again.
        val third = second.copy(treatments = second.treatments.map { it.copy(page = 2) })

        val combined = PassportMerge.combinePages(listOf(first, second, third))

        assertEquals("Арчи", combined.name?.value)
        assertEquals("643094100012345", combined.chipNumber?.value)
        assertEquals(1, combined.treatments.size)
    }
}
