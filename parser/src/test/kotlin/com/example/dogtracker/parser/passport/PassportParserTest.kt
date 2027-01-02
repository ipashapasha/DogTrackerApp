package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ProcedureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PassportParserTest {
    private val today = LocalDate.of(2027, 1, 2)

    private fun line(text: String, left: Int, top: Int, right: Int, bottom: Int) = TextLine(text, Box(left, top, right, bottom))

    private fun parse(vararg pages: PageText, lang: Lang = Lang.RU) = PassportParser.parse(pages.toList(), today, lang)

    // region The real passport

    @Test
    fun `the real passport gives the chip from its barcode and the breed from its English name`() {
        val draft = PassportParser.parse(realPassportPages, today, Lang.RU)

        assertEquals(Found("643094100012345", Confidence.HIGH, page = 1), draft.chipNumber)
        assertEquals(Found("Австралийская овчарка", Confidence.HIGH, page = 0), draft.breed)
        assertEquals("Australian Shepherd", PassportParser.parse(realPassportPages, today, Lang.EN).breed?.value)
    }

    @Test
    fun `handwriting on the real passport comes back as low-confidence suggestions`() {
        val draft = PassportParser.parse(realPassportPages, today, Lang.RU)

        assertEquals(Found("KLM42", Confidence.LOW, page = 1), draft.tattooNumber)
        assertEquals(Confidence.LOW, draft.name?.confidence)
        // "o1O3 dOKl." isn't a date.
        assertNull(draft.birthDate)
    }

    @Test
    fun `every vaccine sticker on the real passport is a vaccination, dated where the date column reads`() {
        val treatments = PassportParser.parse(realPassportPages, today, Lang.RU).treatments

        assertEquals(
            listOf("Eurican DHPP2 L", "Nobivac Rabies", "Nobivac Rabies", "Nobivac Rabies", "Nobivac RL"),
            treatments.map { it.drug },
        )
        assertTrue(treatments.all { it.kind == ProcedureKind.VACCINE && it.page == 2 })
        // "20.1." over "2022" in the date column; the sticker's own "3-2026" (expiry) is ignored.
        assertEquals(listOf(null, LocalDate.of(2022, 1, 20), null, null, null), treatments.map { it.date })
        // Only the year of the third row is legible.
        assertEquals(2023, treatments[2].yearHint)
    }

    @Test
    fun `labels like "Place barcode here" and "Batch" are not products`() {
        val drugs = PassportParser.parse(realPassportPages, today, Lang.RU).treatments.map { it.drug }
        assertTrue(drugs.none { it.startsWith("Bar") })
    }

    // endregion

    // region Parasite treatments

    private val parasites = PageText(
        width = 1000,
        height = 1400,
        lines = listOf(
            line("DEGELMINTIZATSIYA / DEWORMING", 200, 40, 800, 80),
            line("Dara/Date", 100, 100, 180, 120),
            line("Name of product", 300, 100, 600, 120),
            line("12.03.2026", 90, 160, 220, 190),
            line("Milbemax", 300, 160, 450, 190),
            line("Exp 05.2027", 300, 195, 450, 215),
            line("03.04", 90, 250, 180, 275),
            line("2026", 90, 280, 180, 300),
            line("NexGard Spectra", 300, 260, 500, 290),
            line("TREATMENT AGAINST ECTOPARASITES", 200, 600, 800, 640),
            line("01.O5.2026", 90, 700, 220, 730),
            line("Bravecto", 300, 700, 450, 730),
            line("15.06.2O26", 90, 800, 220, 830),
            line("NexGard", 300, 800, 450, 830),
            line("10.02.2028", 90, 900, 220, 930),
            line("Simparica", 300, 900, 450, 930),
        ),
    )

    @Test
    fun `parasite treatments take their kind from the product and combined ones from the section`() {
        val treatments = parse(parasites).treatments

        assertEquals(listOf("Milbemax", "NexGard Spectra", "Bravecto", "NexGard", "Simparica"), treatments.map { it.drug })
        assertEquals(
            listOf(ProcedureKind.DEWORM, ProcedureKind.DEWORM, ProcedureKind.FLEA_TICK, ProcedureKind.FLEA_TICK, ProcedureKind.FLEA_TICK),
            treatments.map { it.kind },
        )
    }

    @Test
    fun `dates are read through letters that look like digits, and future ones are dropped`() {
        val dates = parse(parasites).treatments.map { it.date }

        assertEquals(
            listOf(
                LocalDate.of(2026, 3, 12),
                // "03.04" over "2026".
                LocalDate.of(2026, 4, 3),
                LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 6, 15),
                // 2028 hasn't happened yet.
                null,
            ),
            dates,
        )
    }

    @Test
    fun `a page photographed twice gives each dated treatment once`() {
        val treatments = parse(parasites, parasites).treatments
        assertEquals(4, treatments.count { it.date != null })
        assertEquals(1, treatments.count { it.drug == "Milbemax" })
        // Without a date two entries can't be told apart from one, so both stay for the review.
        assertEquals(2, treatments.count { it.drug == "Simparica" })
    }

    // endregion

    // region A printed profile

    private val printedProfile = PageText(
        width = 1000,
        height = 1400,
        lines = listOf(
            line("Klichka / Name", 100, 100, 300, 130),
            line("Archie", 120, 140, 400, 180),
            line("Poroda / Breed: Border colie", 100, 220, 900, 260),
            line("Data rozhdeniya / Date of birth 02.08.2021", 100, 300, 900, 340),
            line("Microchip number", 100, 400, 500, 430),
            line("643 O98 100 O12 345", 120, 440, 600, 480),
            line("Tattoo number abc 123", 100, 520, 700, 560),
        ),
    )

    @Test
    fun `a printed profile is read from its English labels`() {
        val draft = parse(printedProfile, lang = Lang.EN)

        assertEquals(Found("Archie", Confidence.LOW, 0), draft.name)
        assertEquals(Found("Border Collie", Confidence.HIGH, 0), draft.breed)
        assertEquals(LocalDate.of(2021, 8, 2), draft.birthDate?.value)
        // No barcode: the digits under the label, with the O's read as zeros.
        assertEquals(Found("643098100012345", Confidence.MEDIUM, 0), draft.chipNumber)
        assertEquals("ABC 123", draft.tattooNumber?.value)
    }

    @Test
    fun `a breed not in the list is kept as written, with low confidence`() {
        val page = printedProfile.copy(lines = listOf(line("Breed Xoloitzcuintle", 100, 100, 700, 140)))
        assertEquals(Found("Xoloitzcuintle", Confidence.LOW, 0), parse(page).breed)
    }

    @Test
    fun `pages with nothing of the passport give an empty draft`() {
        val page = PageText(1000, 1000, listOf(line("Shopping list: milk, bread", 100, 100, 800, 140)))
        assertTrue(parse(page).isEmpty)
        assertTrue(parse().isEmpty)
    }

    // endregion
}
