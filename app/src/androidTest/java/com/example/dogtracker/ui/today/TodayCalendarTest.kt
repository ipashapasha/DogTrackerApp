package com.example.dogtracker.ui.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.calendar.label
import com.example.dogtracker.domain.calendar.shift
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class TodayCalendarTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val locale = context.resources.configuration.locales[0]
    private val today = LocalDate.of(2027, 1, 1)
    private val week = CalendarPeriod.of(CalendarView.WEEK, today)

    @Before
    fun setUp() {
        rule.setContent {
            var period by remember { mutableStateOf(week) }
            DogTrackerTheme {
                TodayCalendar(
                    period = period,
                    today = today,
                    marks = mapOf(LocalDate.of(2026, 12, 30) to listOf(DayMark(1, CareCategory.MEDS, MarkStatus.OVERDUE))),
                    names = mapOf(1L to "Fleas"),
                    onPeriodChange = { period = it },
                )
            }
        }
    }

    private fun day(date: LocalDate) = DateTimeFormatter.ofPattern("d MMMM", locale).format(date)

    @Test
    fun startsOnThisWeekWithTodayHighlighted() {
        rule.onNodeWithText(week.label(locale)).assertExists()
        rule.onNodeWithText(context.getString(R.string.calendar_week)).assertIsSelected()
        rule.onNode(hasContentDescription(context.getString(R.string.calendar_today, day(today)))).assertExists()
        val overdue = context.getString(
            R.string.calendar_day_marks,
            day(LocalDate.of(2026, 12, 30)),
            context.getString(R.string.calendar_mark, "Fleas", context.getString(R.string.calendar_status_overdue)),
        )
        rule.onNode(hasContentDescription(overdue)).assertExists()
    }

    @Test
    fun switchingToMonthPagesByMonthWithoutALegend() {
        rule.onNodeWithText(context.getString(R.string.calendar_month)).performClick()
        val january = CalendarPeriod.of(CalendarView.MONTH, today)
        rule.onNodeWithText(january.label(locale)).assertExists()
        rule.onNodeWithText(context.getString(R.string.category_meds)).assertDoesNotExist()

        rule.onNodeWithContentDescription(context.getString(R.string.calendar_next_month)).performClick()
        rule.onNodeWithText(january.shift(1).label(locale)).assertExists()

        // Tapping the period label goes back to today's month.
        rule.onNodeWithText(january.shift(1).label(locale)).performClick()
        rule.onNodeWithText(january.label(locale)).assertExists()
    }

    @Test
    fun arrowsAndSwipesPageByWeek() {
        rule.onNodeWithContentDescription(context.getString(R.string.calendar_previous_week)).performClick()
        rule.onNodeWithText(week.shift(-1).label(locale)).assertExists()

        // The days follow the finger; a swipe left across the row settles on the next week.
        rule.onNode(hasContentDescription(day(LocalDate.of(2026, 12, 23)))).performTouchInput { swipeLeft(startX = right, endX = left - width * 4) }
        rule.onNodeWithText(week.label(locale)).assertExists()
        rule.onNode(hasContentDescription(context.getString(R.string.calendar_today, day(today)))).assertExists()

        rule.onNode(hasContentDescription(day(LocalDate.of(2026, 12, 29)))).performTouchInput { swipeRight(startX = left, endX = right + width * 4) }
        rule.onNodeWithText(week.shift(-1).label(locale)).assertExists()
    }
}
