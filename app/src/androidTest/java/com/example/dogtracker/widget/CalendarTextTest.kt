package com.example.dogtracker.widget

import android.content.Context
import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.widget.TwoWeeks
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class CalendarTextTest {
    private val today = LocalDate.of(2027, 1, 2)
    private val marks = mapOf(
        LocalDate.of(2027, 1, 5) to listOf(DayMark(7, CareCategory.CARE, MarkStatus.PLANNED)),
        LocalDate.of(2027, 1, 1) to listOf(DayMark(null, CareCategory.WEIGHT, MarkStatus.DONE)),
    )

    private fun context(tag: String): Context {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return base.createConfigurationContext(config)
    }

    private fun text(context: Context) = CalendarText.from(context, TwoWeeks.build(today, marks), mapOf(7L to "Груминг"))

    @Test
    fun russianHasTheMonthAndLowercaseWeekdays() {
        val text = text(context("ru-RU"))
        assertEquals("Январь", text.month)
        assertEquals(listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс"), text.weekdays)
        assertEquals(2, text.weeks.size)
        assertEquals(7, text.weeks[1].size)
    }

    @Test
    fun englishReadsLikeTheApp() {
        val text = text(context("en-US"))
        assertEquals("January", text.month)
        assertEquals("Mon", text.weekdays.first())
    }

    @Test
    fun talkBackHearsTheDayAndWhatsOnIt() {
        val ru = context("ru-RU")
        val days = text(ru).weeks.flatten().associate { it.day.date to it.description }

        val planned = ru.getString(
            R.string.calendar_day_marks,
            "5 января",
            ru.getString(R.string.calendar_mark, "Груминг", ru.getString(R.string.calendar_status_planned)),
        )
        assertEquals(planned, days[LocalDate.of(2027, 1, 5)])
        // A weight has no procedure: it's named by its category.
        val weight = ru.getString(R.string.calendar_mark, ru.getString(R.string.category_weight), ru.getString(R.string.calendar_status_done))
        assertEquals(ru.getString(R.string.calendar_day_marks, "1 января", weight), days[LocalDate.of(2027, 1, 1)])
        assertEquals(ru.getString(R.string.calendar_today, "2 января"), days[today])
        assertEquals("10 января", days[LocalDate.of(2027, 1, 10)])
    }
}
