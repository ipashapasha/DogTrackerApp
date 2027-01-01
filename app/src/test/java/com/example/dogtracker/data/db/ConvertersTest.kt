package com.example.dogtracker.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun `instant round trip`() {
        val instant = Instant.parse("2027-01-01T09:30:00.123Z")
        assertEquals(instant, converters.epochMillisToInstant(converters.instantToEpochMillis(instant)))
        assertNull(converters.instantToEpochMillis(null))
    }

    @Test
    fun `local date round trip`() {
        val date = LocalDate.of(2023, 3, 14)
        assertEquals(date, converters.epochDayToLocalDate(converters.localDateToEpochDay(date)))
        assertNull(converters.localDateToEpochDay(null))
    }

    @Test
    fun `keywords round trip including quotes and cyrillic`() {
        val keywords = listOf("мильбемакс", "drops \"x\"", "")
        assertEquals(keywords, converters.jsonToStringList(converters.stringListToJson(keywords)))
        assertEquals(emptyList<String>(), converters.jsonToStringList("[]"))
    }
}
