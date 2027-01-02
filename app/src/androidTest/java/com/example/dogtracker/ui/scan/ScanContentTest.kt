package com.example.dogtracker.ui.scan

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Box
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.TreatmentDraft
import com.example.dogtracker.parser.passport.PageText
import com.example.dogtracker.parser.passport.TextLine
import com.example.dogtracker.scan.ScanPage
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScanContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val events = mutableListOf<String>()
    private val actions = ScanActions(
        onClose = { events += "close" },
        onShoot = { events += "shoot" },
        onGallery = { events += "gallery" },
        onAllowCamera = { events += "allow" },
        onOpenSettings = { events += "settings" },
        onRetake = { events += "retake $it" },
        onCancelRetake = { events += "cancel retake" },
        onDelete = { events += "delete $it" },
        onRecognize = { events += "recognize" },
        onCancelRecognition = { events += "cancel recognition" },
        onBackToPages = { events += "back to pages" },
    )
    // Page files don't exist here; the thumbnails just stay empty.
    private val twoPages = ScanUiState(origin = ScanOrigin.PET, pages = listOf(ScanPage(1, "/none/1.jpg"), ScanPage(2, "/none/2.jpg")))

    private var state by mutableStateOf(ScanUiState(origin = ScanOrigin.PET))

    private fun show(camera: CameraAccess) {
        rule.setContent {
            DogTrackerTheme { ScanContent(state = state, camera = camera, flashOn = false, preview = { Box {} }, actions = actions) }
        }
    }

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    @Test
    fun withoutPermissionItExplainsAndOffersTheGallery() {
        show(CameraAccess.NotAsked)
        rule.onNodeWithText(string(R.string.scan_camera_body)).assertExists()
        rule.onNodeWithContentDescription(string(R.string.scan_shutter)).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.scan_camera_allow)).performClick()
        rule.onNodeWithText(string(R.string.scan_gallery)).performClick()
        assertEquals(listOf("allow", "gallery"), events)
    }

    @Test
    fun aBlockedPermissionLeadsToSettings() {
        show(CameraAccess.Blocked)
        rule.onNodeWithText(string(R.string.scan_camera_blocked)).assertExists()
        rule.onNodeWithText(string(R.string.scan_camera_settings)).performClick()
        assertEquals(listOf("settings"), events)
    }

    @Test
    fun theCameraShootsAndRecognizeCountsThePages() {
        state = twoPages
        show(CameraAccess.Granted)
        rule.onNodeWithText(string(R.string.scan_hint)).assertExists()
        rule.onNodeWithContentDescription(string(R.string.scan_shutter)).performClick()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.scan_recognize, 2, 2)).performClick()
        rule.onNodeWithContentDescription(string(R.string.scan_close)).performClick()
        assertEquals(listOf("shoot", "recognize", "close"), events)
    }

    @Test
    fun aPageOpensWithRetakeAndDelete() {
        state = twoPages
        show(CameraAccess.Granted)
        rule.onNodeWithContentDescription(string(R.string.scan_page, 2)).performClick()
        rule.onNodeWithText(string(R.string.scan_page_retake)).performClick()
        rule.onNodeWithContentDescription(string(R.string.scan_page, 1)).performClick()
        rule.onNodeWithText(string(R.string.scan_page_delete)).performClick()
        assertEquals(listOf("retake 1", "delete 0"), events)
    }

    @Test
    fun aRetakeSaysWhichPageAndCanBeCancelled() {
        state = twoPages.copy(retaking = 1)
        show(CameraAccess.Granted)
        rule.onNodeWithText(string(R.string.scan_retake_hint, 2)).assertExists()
        // No "recognize" while a page is being retaken.
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.scan_recognize, 2, 2)).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.scan_retake_cancel)).performClick()
        assertEquals(listOf("cancel retake"), events)
    }

    @Test
    fun messagesAreShown() {
        state = twoPages.copy(message = ScanMessage.CAMERA_FAILED)
        show(CameraAccess.Granted)
        rule.onNodeWithText(string(R.string.scan_message_camera_failed)).assertExists()
    }

    @Test
    fun recognitionShowsProgressAndCanBeCancelled() {
        state = twoPages.copy(phase = ScanPhase.Recognizing(done = 1, total = 2))
        show(CameraAccess.Granted)
        rule.onNodeWithText(string(R.string.scan_recognizing, 2, 2)).assertExists()
        rule.onNodeWithText(string(R.string.scan_recognize_cancel)).performClick()
        assertEquals(listOf("cancel recognition"), events)
    }

    @Test
    fun theRecognizedTextIsShownPageByPage() {
        state = twoPages.copy(
            phase = ScanPhase.Recognized(
                listOf(
                    PageText(100, 100, listOf(TextLine("NOBIVAC RABIES", Box(0, 0, 10, 10))), barcodes = listOf("643098100012345")),
                    PageText(100, 100, emptyList()),
                ),
                PassportDraft(
                    chipNumber = Found("643094100012345", Confidence.HIGH, 0),
                    treatments = listOf(TreatmentDraft(ProcedureKind.VACCINE, "Nobivac Rabies", date = null, yearHint = 2023, page = 0)),
                ),
            ),
        )
        show(CameraAccess.Granted)
        rule.onNodeWithText("NOBIVAC RABIES").assertExists()
        rule.onNodeWithText(string(R.string.scan_understood_title)).assertExists()
        rule.onNodeWithText(string(R.string.profile_chip) + ": 643 094 100 012 345").assertExists()
        rule.onNodeWithText(string(R.string.procedure_vaccine) + ": Nobivac Rabies · 2023").assertExists()
        rule.onNodeWithText(string(R.string.scan_recognized_barcodes, "643098100012345")).assertExists()
        rule.onNodeWithText(string(R.string.scan_recognized_empty)).assertExists()
        rule.onNodeWithText(string(R.string.scan_recognized_back)).performClick()
        assertEquals(listOf("back to pages"), events)
    }
}
