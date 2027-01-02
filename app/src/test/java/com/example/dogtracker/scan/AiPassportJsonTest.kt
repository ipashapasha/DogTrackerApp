package com.example.dogtracker.scan

import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AiPassportJsonTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun `a clean answer becomes a draft with medium confidence`() {
        val answer = """{"name": "Арчи", "breed": "Австралийская овчарка", "birthDate": "2021-08-02", "chipNumber": "643 094 100 012 345",
            "tattooNumber": "клм 42", "treatments": [{"kind": "vaccination", "product": "Nobivac Rabies", "date": "2023-01-18"}]}"""
        val draft = AiPassportJson.parse(answer, page = 2, today = today)!!

        assertEquals("Арчи", draft.name?.value)
        assertEquals(Confidence.MEDIUM, draft.name?.confidence)
        assertEquals(2, draft.name?.page)
        assertEquals(LocalDate.of(2021, 8, 2), draft.birthDate?.value)
        assertEquals("643094100012345", draft.chipNumber?.value)
        assertEquals("КЛМ 42", draft.tattooNumber?.value)
        assertEquals(ProcedureKind.VACCINE, draft.treatments.single().kind)
        assertEquals(LocalDate.of(2023, 1, 18), draft.treatments.single().date)
    }

    @Test
    fun `text around the JSON, code fences and extra keys are tolerated`() {
        val answer = "Here you go:\n```json\n{\"breed\": \"Бордер-колли\", \"color\": \"black\", \"treatments\": []}\n```"
        assertEquals("Бордер-колли", AiPassportJson.parse(answer, 0, today)?.breed?.value)
    }

    @Test
    fun `nonsense values are dropped`() {
        val answer = """{"name": "null", "breed": "unknown", "birthDate": "2031-05-05", "chipNumber": "12345", "tattooNumber": " ",
            "treatments": [
                {"kind": "haircut", "product": "Trim", "date": "2024-01-01"},
                {"kind": "deworming", "product": "", "date": "2024-01-01"},
                {"kind": "ticks_fleas", "product": "Bravecto", "date": "31.12.2024"},
                {"kind": "Vaccination", "product": "Rabisin", "date": "1985-03-01"}
            ]}"""
        val draft = AiPassportJson.parse(answer, 0, today)!!

        assertNull(draft.name)
        assertNull(draft.breed)
        assertNull(draft.birthDate)
        assertNull(draft.chipNumber)
        assertNull(draft.tattooNumber)
        // The kind and product are kept; the dates aren't ISO or are too old.
        assertEquals(listOf("Bravecto", "Rabisin"), draft.treatments.map { it.drug })
        assertTrue(draft.treatments.all { it.date == null })
    }

    @Test
    fun `an answer that isn't JSON gives nothing`() {
        assertNull(AiPassportJson.parse("I can't read this page.", 0, today))
        assertNull(AiPassportJson.parse("{not json at all}", 0, today))
    }
}
