package com.example.dogtracker.ui.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.ProcedureRef
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class ConfirmContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 1)
    private val now = LocalDateTime.of(2027, 1, 1, 12, 0)
    private val types = BuiltInProcedure.entries.mapIndexed { i, kind ->
        ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
    }

    private val events = mutableListOf<String>()

    @Before
    fun setUp() {
        val review = Review(
            phrase = "deworming milbemax and bath shampoo",
            drafts = listOf(
                ReviewDraft(Draft(DraftKind.PROCEDURE, ProcedureRef.BuiltIn(ProcedureKind.DEWORM), now, drug = "Milbemax")),
                ReviewDraft(Draft(DraftKind.PROCEDURE, ProcedureRef.BuiltIn(ProcedureKind.BATH), now, drug = "shampoo")),
            ),
            source = EventSource.TEXT,
            today = today,
            lastWeightGrams = null,
        )
        val actions = VoiceSheetActions(
            onToggleDraft = { events += "toggle $it" },
            onDraftDrug = { i, drug -> events += "drug $i $drug" },
            onDraftNote = { i, note -> events += "note $i $note" },
            onSaveReview = { events += "save" },
        )
        rule.setContent {
            DogTrackerTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { ConfirmContent(review, types, actions) }
            }
        }
    }

    private fun string(id: Int) = context.getString(id)

    @Test
    fun medicationsShowADrugAndGroomingANote() {
        rule.onNodeWithText(string(R.string.voice_drug)).assertExists()
        rule.onNodeWithText(string(R.string.procedure_note)).assertExists()
        rule.onNodeWithText(context.getString(R.string.with_chevron, "Milbemax")).assertExists()
        rule.onNodeWithText(context.getString(R.string.with_chevron, "shampoo")).assertExists()
    }

    @Test
    fun theNoteRowEditsTheNote() {
        rule.onNodeWithText(context.getString(R.string.with_chevron, "shampoo")).performClick()
        rule.onNode(hasText("shampoo") and hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput("new shampoo")
        rule.onNodeWithText(string(R.string.voice_done)).performClick()

        assertEquals(listOf("note 1 new shampoo"), events)
    }

    @Test
    fun theDrugRowEditsTheDrug() {
        rule.onNodeWithText(context.getString(R.string.with_chevron, "Milbemax")).performClick()
        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput("Drontal")
        rule.onNodeWithText(string(R.string.voice_done)).performClick()

        assertEquals(listOf("drug 0 Drontal"), events)
    }

    @Test
    fun checkboxesAndSaveReachTheActions() {
        rule.onNodeWithText(context.getString(R.string.procedure_bath)).performClick()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.voice_save_records, 2, 2)).performClick()

        assertEquals(listOf("toggle 1", "save"), events)
    }

    private fun hasSetTextAction() = androidx.compose.ui.test.hasSetTextAction()
}
