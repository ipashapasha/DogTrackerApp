package com.example.dogtracker.ui.history

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class HistoryEditSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 1)
    private val at = LocalDateTime.of(2027, 1, 1, 9, 0)

    private data class Saved(val drug: String?, val grams: Int?, val note: String?)

    private val saved = mutableListOf<Saved>()

    private fun edit(builtIn: BuiltInProcedure, drug: String? = null, note: String? = null) {
        val type = ProcedureType(id = 1, dogId = 1, builtIn = builtIn, intervalDays = builtIn.defaultIntervalDays)
        val event = Event(
            id = 10, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = 1, at = Instant.parse("2027-01-01T09:00:00Z"),
            drug = drug, note = note, source = EventSource.VOICE, createdAt = Instant.parse("2027-01-01T09:00:00Z"),
        )
        rule.setContent {
            DogTrackerTheme {
                HistoryEditSheet(
                    item = HistoryItem(event, at, type),
                    today = today,
                    onSave = { _, d, g, n -> saved += Saved(d, g, n) },
                    onDismiss = {},
                )
            }
        }
    }

    private fun string(id: Int) = context.getString(id)

    @Test
    fun aVaccinationEditsItsDrug() {
        edit(BuiltInProcedure.VACCINE, drug = "Nobivac")
        rule.onNodeWithText(string(R.string.procedure_note)).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.voice_drug)).performTextClearance()
        rule.onNodeWithText(string(R.string.voice_drug)).performTextInput("Eurican")
        rule.onNodeWithText(string(R.string.history_save)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(Saved("Eurican", null, null)), saved)
    }

    @Test
    fun aBathEditsANoteAndClearsAnOldDrug() {
        // Saved before grooming had notes: the remark is in the drug field and shows as the note.
        edit(BuiltInProcedure.BATH, drug = "shampoo")
        rule.onNodeWithText(string(R.string.voice_drug)).assertDoesNotExist()
        rule.onNodeWithText("shampoo").assertExists()
        rule.onNodeWithText(string(R.string.procedure_note)).performTextClearance()
        rule.onNodeWithText(string(R.string.procedure_note)).performTextInput("new shampoo")
        rule.onNodeWithText(string(R.string.history_save)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(Saved("", null, "new shampoo")), saved)
    }
}
