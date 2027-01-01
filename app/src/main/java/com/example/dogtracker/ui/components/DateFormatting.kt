package com.example.dogtracker.ui.components

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Short localized dates in the design's style: "пт, 1 янв" / "Fri, Jan 1", "30 дек" / "Dec 30". */
class ShortDateFormatter(private val locale: Locale) {
    private val weekdayDayMonth = formatter("EEEdMMM")
    private val dayMonth = formatter("dMMM")
    private val dayMonthYear = formatter("dMMMy")

    /** "пт, 1 янв". */
    fun weekdayDayMonth(date: LocalDate): String = weekdayDayMonth.format(date).withoutDots()

    /** "30 дек"; the year is added only for dates more than about half a year from [today]. */
    fun dayMonth(date: LocalDate, today: LocalDate): String {
        val nearby = date.year == today.year || abs(ChronoUnit.DAYS.between(today, date)) < NEARBY_DAYS
        return (if (nearby) dayMonth else dayMonthYear).format(date).withoutDots()
    }

    fun capitalize(text: String): String = text.replaceFirstChar { it.titlecase(locale) }

    private fun formatter(skeleton: String) =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    private companion object {
        const val NEARBY_DAYS = 183
    }

    // Russian CLDR abbreviations end with a dot ("янв."); the design shows them without.
    private fun String.withoutDots() = replace(".", "")
}

@Composable
fun rememberShortDateFormatter(): ShortDateFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { ShortDateFormatter(locale) }
}
