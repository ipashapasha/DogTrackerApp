package com.example.dogtracker.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

// Android's best-pattern lookup isn't available on the plain JVM, so this runs on a device.
@RunWith(AndroidJUnit4::class)
class ShortDateFormatterTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val ru = ShortDateFormatter(Locale.forLanguageTag("ru-RU"))
    private val en = ShortDateFormatter(Locale.forLanguageTag("en-US"))

    @Test
    fun russianAbbreviationsLoseTheirDots() {
        assertEquals("пт, 1 янв", ru.weekdayDayMonth(today))
        assertEquals("30 дек", ru.dayMonth(LocalDate.of(2026, 12, 30), today))
    }

    @Test
    fun englishReadsMonthFirst() {
        assertEquals("Fri, Jan 1", en.weekdayDayMonth(today))
        assertEquals("Dec 30", en.dayMonth(LocalDate.of(2026, 12, 30), today))
    }

    @Test
    fun theYearShowsOnlyForDatesFarFromToday() {
        // Same year: no year even in December.
        assertEquals("Dec 31", en.dayMonth(LocalDate.of(2027, 12, 31), today))
        // Another year but within half a year: still no year.
        assertEquals("Jun 1", en.dayMonth(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 11, 1)))
        // Over half a year away in another year: with the year.
        assertEquals("Mar 14, 2026", en.dayMonth(LocalDate.of(2026, 3, 14), today))
        // CLDR puts a no-break space before "г".
        assertEquals("14 мар 2026 г", ru.dayMonth(LocalDate.of(2026, 3, 14), today).replace('\u00A0', ' ').replace('\u202F', ' '))
    }

    @Test
    fun capitalizeFollowsTheLocale() {
        assertEquals("Пт, 1 янв", ru.capitalize(ru.weekdayDayMonth(today)))
    }
}
