package com.example.dogtracker.ui.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class HistoryScrollTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2027, 1, 2)

    /** A note a day for 60 days: far more than fits on screen. */
    private val events = (0L until 60L).map { back ->
        Event(
            id = back + 1, dogId = 1, kind = EventKind.NOTE, at = today.minusDays(back).atTime(9, 0).toInstant(ZoneOffset.UTC),
            note = "note ${today.minusDays(back)}", source = EventSource.TEXT, createdAt = Instant.EPOCH,
        )
    }

    @Test
    fun aDayFromTheCalendarWidgetIsScrolledTo() {
        var scrolled = 0
        var target by mutableStateOf<LocalDate?>(null)
        val state = HistoryUiState(today = today, days = HistoryList.build(events, emptyList(), HistoryFilter.ALL, ZoneOffset.UTC), noRecords = false)
        rule.setContent {
            DogTrackerTheme {
                HistoryContent(state, onFilter = {}, onEdit = {}, onDelete = {}, scrollToDate = target, onScrolledToDate = { scrolled++; target = null })
            }
        }
        val old = today.minusDays(45)
        rule.onNodeWithText("note $old", substring = true).assertDoesNotExist()

        target = old
        rule.waitForIdle()

        rule.onNodeWithText("note $old", substring = true).assertIsDisplayed()
        assertEquals(1, scrolled)
    }
}
