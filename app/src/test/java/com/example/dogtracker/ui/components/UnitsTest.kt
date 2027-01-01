package com.example.dogtracker.ui.components

import com.example.dogtracker.parser.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class UnitsTest {
    @Test
    fun `typed weights accept a comma or a dot`() {
        assertEquals(18_600, parseKgToGrams("18,6"))
        assertEquals(18_600, parseKgToGrams(" 18.6 "))
        assertEquals(200_000, parseKgToGrams("200"))
    }

    @Test
    fun `implausible weights are rejected`() {
        assertNull(parseKgToGrams(""))
        assertNull(parseKgToGrams("0"))
        assertNull(parseKgToGrams("-3"))
        assertNull(parseKgToGrams("200.1"))
        assertNull(parseKgToGrams("восемнадцать"))
    }

    @Test
    fun `russian is russian, everything else is english`() {
        assertEquals(Lang.RU, Locale.forLanguageTag("ru-RU").toLang())
        assertEquals(Lang.EN, Locale.forLanguageTag("en-GB").toLang())
        assertEquals(Lang.EN, Locale.forLanguageTag("ka-GE").toLang())
    }
}
