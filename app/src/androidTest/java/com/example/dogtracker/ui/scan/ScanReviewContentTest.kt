package com.example.dogtracker.ui.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.domain.passport.PassportReview
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.TreatmentDraft
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ScanReviewContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 2)
    private val events = mutableListOf<String>()
    private val actions = ScanActions(
        onBackToPages = { events += "back" },
        onToggleField = { events += "toggle $it" },
        onEditField = { field, value -> events += "edit $field $value" },
        onToggleTreatment = { events += "toggle treatment $it" },
        onEditTreatment = { id, kind, drug, date -> events += "edit treatment $id $kind $drug $date" },
        onSaveReview = { events += "save" },
        onDownloadModel = { events += "download" },
        onRecognizeAgain = { events += "again" },
    )

    private val draft = PassportDraft(
        name = Found("Arhime", Confidence.LOW, 0),
        breed = Found("Australian Shepherd", Confidence.HIGH, 0),
        chipNumber = Found("643094100012345", Confidence.HIGH, 1),
        treatments = listOf(
            TreatmentDraft(ProcedureKind.VACCINE, "Eurican DHPP2 L", date = null, yearHint = 2023, page = 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2022, 1, 20), 2022, page = 2),
            TreatmentDraft(ProcedureKind.VACCINE, "Nobivac RL", LocalDate.of(2026, 7, 1), 2026, page = 2),
        ),
    )

    private fun show(
        review: PassportReview,
        saving: Boolean = false,
        fillsForm: Boolean = false,
        unreadable: List<Int> = emptyList(),
        handwritingRead: Boolean = false,
        offer: AiOffer? = null,
    ) {
        rule.setContent {
            DogTrackerTheme {
                ScanReviewContent(
                    review, saving, actions,
                    fillsForm = fillsForm, unreadablePages = unreadable, handwritingRead = handwritingRead, aiOffer = offer,
                )
            }
        }
    }

    private fun review() = PassportReview.from(
        draft,
        Dog(id = 1, name = "Archie", breed = null),
        mapOf(ProcedureKind.VACCINE to setOf(LocalDate.of(2026, 7, 1))),
        today,
    )

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    /** The checkbox in the row that shows [text]. */
    private fun checkboxOf(text: String) = rule.onNode(isToggleable() and hasAnySibling(hasText(text, substring = true)))

    @Test
    fun confidentNewValuesAreCheckedAndHandwritingIsMarked() {
        show(review())
        checkboxOf("Australian Shepherd").assertIsOn()
        checkboxOf("643 094 100 012 345").assertIsOn()
        // The handwritten name would replace "Archie": shown, not applied.
        checkboxOf("Arhime").assertIsOff()
        rule.onNodeWithText(string(R.string.scan_review_now, "Archie")).assertExists()
        rule.onNodeWithText(string(R.string.scan_review_check)).assertExists()
    }

    @Test
    fun treatmentsWithoutADateOrAlreadyRecordedStartUnchecked() {
        show(review())
        checkboxOf("Nobivac Rabies").performScrollTo().assertIsOn()
        checkboxOf("Eurican DHPP2 L").assertIsOff()
        rule.onNodeWithText(string(R.string.scan_review_pick_date)).assertExists()
        checkboxOf("Nobivac RL").assertIsOff()
        rule.onAllNodesWithText(string(R.string.scan_review_already), substring = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun aFieldIsCorrectedInADialog() {
        show(review())
        rule.onNodeWithText("Arhime").performClick()
        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput("Archie")
        rule.onNodeWithText(string(R.string.voice_done)).performClick()
        checkboxOf("Australian Shepherd").performClick()
        assertEquals(listOf("edit NAME Archie", "toggle BREED"), events)
    }

    @Test
    fun aTreatmentIsCorrectedInADialog() {
        show(review())
        rule.onNodeWithText("Eurican DHPP2 L").performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.procedure_deworm)).performClick()
        rule.onNodeWithText(string(R.string.voice_done)).performClick()
        assertEquals(listOf("edit treatment 0 DEWORM Eurican DHPP2 L null"), events)
    }

    @Test
    fun saveNeedsSomethingToSave() {
        show(review())
        rule.onNodeWithText(string(R.string.scan_review_save)).assertIsEnabled().performClick()
        rule.onNodeWithText(string(R.string.scan_recognized_back)).performClick()
        assertEquals(listOf("save", "back"), events)
    }

    @Test
    fun anEmptyResultSaysSoAndOnlyGoesBack() {
        show(PassportReview.from(PassportDraft(), Dog(id = 1), emptyMap(), today))
        rule.onNodeWithText(string(R.string.scan_review_nothing)).assertExists()
        rule.onNodeWithText(string(R.string.scan_review_save)).assertIsNotEnabled()
    }

    @Test
    fun nothingCanBeSavedTwice() {
        show(review(), saving = true)
        rule.onNodeWithText(string(R.string.scan_review_save)).assertIsNotEnabled()
        rule.onNodeWithText(string(R.string.scan_recognized_back)).assertIsNotEnabled()
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun fromOnboardingTheButtonFillsTheForm() {
        show(review(), fillsForm = true)
        rule.onNodeWithText(string(R.string.scan_review_save)).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.scan_review_fill)).performClick()
        assertEquals(listOf("save"), events)
    }

    @Test
    fun barelyReadablePagesArePointedOut() {
        show(review(), unreadable = listOf(1, 3))
        rule.onNodeWithText(string(R.string.scan_review_unreadable, "2, 4")).assertExists()
    }

    @Test
    fun talkBackKnowsWhatEachCheckboxSaves() {
        show(review())
        rule.onNode(isToggleable() and androidx.compose.ui.test.hasContentDescription(string(R.string.scan_review_item, string(R.string.profile_breed), "Australian Shepherd")))
            .assertIsOn()
    }

    @Test
    fun theModelCanBeDownloadedFromTheReview() {
        show(review(), offer = AiOffer.Downloadable)
        rule.onNodeWithText(string(R.string.scan_ai_offer)).assertExists()
        rule.onNodeWithText(string(R.string.scan_ai_download)).performClick()
        assertEquals(listOf("download"), events)
    }

    @Test
    fun theDownloadShowsItsProgressThenOffersAReRead() {
        var offer by androidx.compose.runtime.mutableStateOf<AiOffer>(AiOffer.Downloading(0.42f))
        rule.setContent { DogTrackerTheme { ScanReviewContent(review(), false, actions, aiOffer = offer) } }
        rule.onNodeWithText(string(R.string.scan_ai_downloading_percent, 42)).assertExists()

        offer = AiOffer.Ready
        rule.onNodeWithText(string(R.string.scan_ai_recognize_again)).performClick()
        offer = AiOffer.Failed
        rule.onNodeWithText(string(R.string.scan_ai_retry)).performClick()
        assertEquals(listOf("again", "download"), events)
    }

    @Test
    fun aReviewWithTheModelsReadingSaysSo() {
        show(review(), handwritingRead = true)
        rule.onNodeWithText(string(R.string.scan_review_hint_ai)).assertExists()
    }
}
