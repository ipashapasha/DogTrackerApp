package com.example.dogtracker.widget

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.ui.components.ShortDateFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class NextEventTextTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resources = context.resources
    private val today = LocalDate.of(2027, 1, 2)
    private val deworm = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.DEWORM, intervalDays = 90)

    private fun item(due: LocalDate) = DueItem(deworm, due, lastDoneOn = null, isPlanned = false)

    private fun text(event: NextEvent) = NextEventText.from(context, event, today)

    @Test
    fun overdueSaysHowManyDaysInTheWarningColor() {
        val text = text(NextEvent.Overdue(item(today.minusDays(2)), days = 2))
        assertEquals(context.getString(R.string.widget_label_overdue), text.label)
        assertEquals(resources.getQuantityString(R.plurals.widget_overdue_days, 2, 2), text.headline)
        assertEquals(context.getString(R.string.procedure_deworm), text.title)
        assertTrue(text.overdue)
        assertEquals("telltail://today?event=2", text.link)
    }

    @Test
    fun todayHasNoTimeSinceProceduresDontHaveOne() {
        val text = text(NextEvent.Today(item(today)))
        assertEquals(context.getString(R.string.widget_label_today), text.label)
        assertEquals(context.getString(R.string.widget_today), text.headline)
        assertFalse(text.overdue)
    }

    @Test
    fun upcomingIsTomorrowThenInDaysThenADate() {
        assertEquals(context.getString(R.string.widget_tomorrow), text(NextEvent.Upcoming(item(today.plusDays(1)), 1)).headline)
        assertEquals(
            resources.getQuantityString(R.plurals.widget_in_days, 5, 5),
            text(NextEvent.Upcoming(item(today.plusDays(5)), 5)).headline,
        )
        val date = today.plusDays(20)
        val far = text(NextEvent.Upcoming(item(date), 20))
        assertEquals(ShortDateFormatter(resources.configuration.locales[0]).dayMonth(date, today), far.headline)
        assertEquals(context.getString(R.string.widget_label_next), far.label)
    }

    @Test
    fun nothingInvitesToSayWhatWasDone() {
        val text = text(NextEvent.Nothing)
        assertEquals(context.getString(R.string.widget_empty), text.headline)
        assertEquals(context.getString(R.string.widget_empty_hint), text.title)
        assertEquals("telltail://today", text.link)
    }
}
