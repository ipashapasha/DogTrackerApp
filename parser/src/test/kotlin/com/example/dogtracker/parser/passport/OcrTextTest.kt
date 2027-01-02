package com.example.dogtracker.parser.passport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OcrTextTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun `labels match with a typo in longer words only`() {
        assertTrue(OcrText.similar("bred", "breed"))
        assertTrue(OcrText.similar("bith", "birth"))
        assertTrue(OcrText.similar("tatoo", "tattoo"))
        assertTrue(OcrText.similar("shephetd", "shepherd"))
        assertFalse(OcrText.similar("sax", "sex"))
        assertFalse(OcrText.similar("game", "namer"))
    }

    @Test
    fun `products match at the start of a word, with a typo only in long names`() {
        assertTrue(OcrText.startsLike("euricanaupvikah", "eurican"))
        assertTrue(OcrText.startsLike("nobivak", "nobivac"))
        assertFalse(OcrText.startsLike("barcode", "bars"))
        assertFalse(OcrText.startsLike("nobi", "nobivac"))
    }

    @Test
    fun `letters that look like digits become digits`() {
        assertEquals("643 098", OcrText.digitsLike("643 O98"))
        assertEquals("15 06 2026", OcrText.digitsLike("15.06.2O26"))
        assertEquals("2  10 ", OcrText.digitsLike("2C.10-"))
    }

    @Test
    fun `dates come from fragments, compact digits and two-digit years`() {
        assertEquals(LocalDate.of(2022, 1, 20) to 2022, OcrText.date(listOf("20.1.", "2022"), today))
        assertEquals(LocalDate.of(2021, 8, 2) to 2021, OcrText.date(listOf("02082021"), today))
        assertEquals(LocalDate.of(2026, 3, 12) to 2026, OcrText.date(listOf("12.03.26"), today))
    }

    @Test
    fun `an impossible or future date gives at most its year`() {
        assertEquals(null to 2023, OcrText.date(listOf("2023"), today))
        assertEquals(null to 2026, OcrText.date(listOf("31.02.2026"), today))
        assertEquals(null to null, OcrText.date(listOf("10.02.2028"), today))
        assertEquals(null to null, OcrText.date(listOf("49 40."), today))
    }
}
