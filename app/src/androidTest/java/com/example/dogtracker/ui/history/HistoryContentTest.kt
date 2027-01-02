package com.example.dogtracker.ui.history

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class HistoryContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 1)
    private val vaccine = ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.VACCINE, intervalDays = 365)
    private val bath = ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21)

    private fun event(id: Long, type: ProcedureType, drug: String? = null, note: String? = null) = Event(
        id = id, dogId = 1, kind = EventKind.PROCEDURE, procedureTypeId = type.id, at = Instant.parse("2027-01-01T09:00:00Z"),
        drug = drug, note = note, source = EventSource.VOICE, createdAt = Instant.parse("2027-01-01T09:00:00Z"),
    )

    private val vaccination = event(10, vaccine, drug = "Nobivac")
    // Saved before grooming had notes: the remark is in the drug field.
    private val oldBath = event(11, bath, drug = "shampoo")
    private val newBath = event(12, bath, note = "new shampoo")

    private val edited = mutableListOf<Long>()
    private val deleted = mutableListOf<Long>()
    private val filters = mutableListOf<HistoryFilter>()

    @Before
    fun setUp() {
        val items = HistoryList.build(listOf(vaccination, oldBath, newBath), listOf(vaccine, bath), HistoryFilter.ALL, ZoneOffset.UTC)
        val state = HistoryUiState(today = today, days = items, noRecords = false)
        rule.setContent {
            DogTrackerTheme {
                HistoryContent(
                    state = state,
                    onFilter = { filters += it },
                    onEdit = { edited += it.event.id },
                    onDelete = { deleted += it.event.id },
                )
            }
        }
    }

    private fun quoted(text: String) = context.getString(R.string.quoted, text)

    @Test
    fun vaccinationsShowTheDrugAndGroomingShowsTheNote() {
        rule.onNode(hasText("Nobivac", substring = true), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(quoted("new shampoo"), useUnmergedTree = true).assertExists()
        // The old bath's drug is shown as its note, and not again in the subtitle.
        rule.onNodeWithText(quoted("shampoo"), useUnmergedTree = true).assertExists()
        rule.onAllNodes(hasText("shampoo", substring = true), useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun theMenuOffersEditAndDelete() {
        val vaccineName = context.getString(R.string.procedure_vaccine)
        rule.onNodeWithContentDescription(context.getString(R.string.history_more, vaccineName)).performClick()
        rule.onNodeWithText(context.getString(R.string.history_edit)).performClick()
        assertEquals(listOf(10L), edited)

        rule.onNodeWithContentDescription(context.getString(R.string.history_more, vaccineName)).performClick()
        rule.onNodeWithText(context.getString(R.string.history_delete)).performClick()
        assertEquals(listOf(10L), deleted)
    }

    @Test
    fun talkBackGetsEditAndDeleteAsActions() {
        val labels = SemanticsMatcher("has edit and delete actions") { node ->
            node.config.getOrElseNullable(SemanticsActions.CustomActions) { null }?.map { it.label } ==
                listOf(context.getString(R.string.history_edit), context.getString(R.string.history_delete))
        }
        assertEquals(3, rule.onAllNodes(labels).fetchSemanticsNodes().size)
    }

    @Test
    fun filtersReportTheChoice() {
        rule.onNodeWithText(context.getString(R.string.history_filter_all)).assertIsSelected()
        rule.onNodeWithText(context.getString(R.string.history_filter_weight)).performClick()
        assertEquals(listOf(HistoryFilter.WEIGHT), filters)
    }
}
