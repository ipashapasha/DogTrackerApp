package com.example.dogtracker.voice

import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.PhraseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class HypothesisPickerTest {
    private val context = ParserContext(now = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC), lang = Lang.RU)
    private fun pick(vararg hypotheses: String) = pickBestParse(hypotheses.toList()) { PhraseParser.parse(it, context) }

    @Test
    fun `a more confident later hypothesis wins`() {
        // The recognizer lost the number in its top guess: that parse needs clarification.
        assertEquals(1, pick("вес кило", "вес 18 кило")?.index)
    }

    @Test
    fun `on a tie the recognizer order decides`() {
        assertEquals(0, pick("искупал вчера", "подстриг когти")?.index)
    }

    @Test
    fun `no hypotheses give nothing`() {
        assertNull(pick())
    }
}
