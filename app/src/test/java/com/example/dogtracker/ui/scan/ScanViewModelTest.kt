package com.example.dogtracker.ui.scan

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import com.example.dogtracker.scan.HandwritingReader
import com.example.dogtracker.scan.AiStatus
import com.example.dogtracker.scan.AiDownload
import com.example.dogtracker.parser.passport.TreatmentDraft
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.PassportImportRepository
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Box
import com.example.dogtracker.parser.passport.PageText
import com.example.dogtracker.parser.passport.TextLine
import com.example.dogtracker.scan.PageRecognizer
import com.example.dogtracker.scan.PageSource
import com.example.dogtracker.scan.PageStore
import com.example.dogtracker.scan.ScanPage
import com.example.dogtracker.testing.FakeDaos
import com.example.dogtracker.testing.FakeSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ScanViewModelTest {
    private class FakePageStore : PageStore {
        val saved = mutableListOf<PageSource>()
        val deleted = mutableListOf<ScanPage>()
        var clears = 0
        var failNext = false
        private var nextId = 1L

        override fun newShotFile() = File("shot-$nextId.jpg")

        override suspend fun save(source: PageSource): ScanPage {
            if (failNext) {
                failNext = false
                error("disk full")
            }
            saved += source
            val id = nextId++
            return ScanPage(id, "page-$id.jpg")
        }

        override suspend fun delete(page: ScanPage) {
            deleted += page
        }

        override suspend fun clear() {
            clears++
        }
    }

    private val store = FakePageStore()
    private val settings = FakeSettingsRepository()
    private val dumps = mutableListOf<List<PageText>>()
    private val daos = FakeDaos()
    private val now = Instant.parse("2027-01-02T12:00:00Z")
    private val failing = mutableSetOf<Long>()
    /** Suspends each page until released, so progress and cancelling can be seen. */
    private var gate: CompletableDeferred<Unit>? = null
    private var recognizerReleases = 0
    private val recognizer = object : PageRecognizer {
        override suspend fun recognize(page: ScanPage): PageText {
            gate?.await()
            if (page.id in failing) error("unreadable")
            val lines = listOf(TextLine("page ${page.id}", Box(300, 100, 500, 130)), TextLine("Nobivac Rabies", Box(300, 200, 500, 230)))
            // Page 2 has a label more, so it counts as read; page 1 barely does.
            return PageText(1000, 1000, if (page.id == 2L) lines + TextLine("Name of vaccine", Box(300, 50, 500, 80)) else lines)
        }

        override fun release() {
            recognizerReleases++
        }
    }
    private lateinit var viewModel: ScanViewModel

    /** The on-device model: unavailable unless a test says otherwise. */
    private class FakeHandwriting : HandwritingReader {
        var status = AiStatus.UNAVAILABLE
        var gate: CompletableDeferred<Unit>? = null
        val downloads = MutableSharedFlow<AiDownload>()
        val read = mutableListOf<Int>()
        var releases = 0

        override fun release() {
            releases++
        }

        override suspend fun status() = status
        override fun download(): Flow<AiDownload> = downloads
        override suspend fun read(page: ScanPage, index: Int, today: LocalDate): PassportDraft? {
            gate?.await()
            read += index
            return PassportDraft(
                name = Found("Арчи", Confidence.MEDIUM, index),
                treatments = listOf(TreatmentDraft(ProcedureKind.VACCINE, "Nobivac", LocalDate.of(2026, 3, 1 + index), 2026, index)),
            )
        }
    }

    private val handwriting = FakeHandwriting()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.types.value = BuiltInProcedure.entries.mapIndexed { i, kind ->
            ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
        }
        val imports = PassportImportRepository(DogRepository(daos.dogDao), daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC })
        viewModel = ScanViewModel(store, settings, recognizer, { LocalDate.of(2027, 1, 2) }, imports, handwriting) { dumps += it }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun state() = viewModel.uiState.value

    private fun pageIds() = state().pages.map { it.id }

    @Test
    fun `closing the scan lets go of the recognizers until the next one`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onShot("/shot/1.jpg")
        advanceUntilIdle()
        assertEquals(0, recognizerReleases)

        viewModel.close()

        assertEquals(1, recognizerReleases)
        assertEquals(1, handwriting.releases)
    }

    @Test
    fun `pages left by an unfinished scan are removed at start`() = runTest {
        advanceUntilIdle()
        assertEquals(1, store.clears)
        assertFalse(state().isOpen)
    }

    @Test
    fun `shots and picked photos are added in order`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onShot("shot-1.jpg")
        advanceUntilIdle()
        viewModel.onPicked(listOf("content://a", "content://b"))
        advanceUntilIdle()

        assertEquals(ScanOrigin.PET, state().origin)
        assertEquals(listOf(1L, 2L, 3L), pageIds())
        assertEquals(
            listOf(PageSource.Shot("shot-1.jpg"), PageSource.Picked("content://a"), PageSource.Picked("content://b")),
            store.saved,
        )
        assertFalse(state().saving)
    }

    @Test
    fun `a retake replaces that page and deletes the old file`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onPicked(listOf("content://a", "content://b"))
        advanceUntilIdle()
        val old = state().pages[0]

        viewModel.retake(0)
        advanceUntilIdle()
        assertEquals(0, state().retaking)
        viewModel.onShot("shot-3.jpg")
        advanceUntilIdle()

        assertEquals(listOf(3L, 2L), pageIds())
        assertNull(state().retaking)
        assertEquals(listOf(old), store.deleted)
    }

    @Test
    fun `deleting a page shifts a pending retake`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onPicked(listOf("content://a", "content://b", "content://c"))
        advanceUntilIdle()

        viewModel.retake(2)
        viewModel.delete(0)
        advanceUntilIdle()
        assertEquals(listOf(2L, 3L), pageIds())
        assertEquals(1, state().retaking)

        // Deleting the page being retaken cancels the retake.
        viewModel.delete(1)
        advanceUntilIdle()
        assertNull(state().retaking)
        assertEquals(listOf(2L), pageIds())
    }

    @Test
    fun `picking beyond the limit keeps the first pages and says so`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onPicked((1..ScanViewModel.MAX_PAGES + 3).map { "content://$it" })
        advanceUntilIdle()

        assertEquals(ScanViewModel.MAX_PAGES, state().pages.size)
        assertEquals(ScanMessage.TOO_MANY_PAGES, state().message)
        viewModel.messageShown()
        advanceUntilIdle()
        assertNull(state().message)
    }

    @Test
    fun `a page that can't be stored is reported and the rest still go in`() = runTest {
        viewModel.open(ScanOrigin.PET)
        store.failNext = true
        viewModel.onPicked(listOf("content://broken", "content://fine"))
        advanceUntilIdle()

        assertEquals(1, state().pages.size)
        assertEquals(ScanMessage.SAVE_FAILED, state().message)
    }

    @Test
    fun `closing ends the scan and removes its pages`() = runTest {
        viewModel.open(ScanOrigin.ONBOARDING)
        viewModel.onShot("shot-1.jpg")
        advanceUntilIdle()
        val clearsBefore = store.clears

        viewModel.close()
        advanceUntilIdle()

        assertFalse(state().isOpen)
        assertTrue(state().pages.isEmpty())
        assertEquals(clearsBefore + 1, store.clears)
    }

    @Test
    fun `opening again while open keeps the session`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.onShot("shot-1.jpg")
        advanceUntilIdle()

        viewModel.open(ScanOrigin.ONBOARDING)
        advanceUntilIdle()

        assertEquals(ScanOrigin.PET, state().origin)
        assertEquals(1, state().pages.size)
    }

    private fun TestScope.twoPages() {
        viewModel.open(ScanOrigin.PET)
        viewModel.onPicked(listOf("content://a", "content://b"))
        advanceUntilIdle()
    }

    @Test
    fun `recognition reads every page in order and reports progress`() = runTest {
        twoPages()
        gate = CompletableDeferred()

        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertEquals(ScanPhase.Recognizing(0, 2), state().phase)

        gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("page 1", "page 2"), dumps.single().map { it.lines.first().text })
        // What the parser made of them, for review; the nearly empty first page is pointed out.
        assertEquals(listOf(0), (state().phase as ScanPhase.Review).unreadablePages)
        val review = (state().phase as ScanPhase.Review).review
        assertEquals(listOf("Nobivac Rabies", "Nobivac Rabies"), review.treatments.map { it.drug })
    }

    @Test
    fun `an unreadable page is left empty, all unreadable is an error`() = runTest {
        twoPages()
        failing += 1L
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertTrue(state().phase is ScanPhase.Review)
        assertTrue(dumps.single()[0].lines.isEmpty())
        assertEquals("page 2", dumps.single()[1].lines.first().text)

        viewModel.backToPages()
        failing += 2L
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertEquals(ScanPhase.Pages, state().phase)
        assertEquals(ScanMessage.RECOGNITION_FAILED, state().message)
    }

    @Test
    fun `cancelling recognition returns to the pages`() = runTest {
        twoPages()
        gate = CompletableDeferred()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()

        viewModel.cancelRecognition()
        gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(ScanPhase.Pages, state().phase)
        assertEquals(2, state().pages.size)
        assertTrue(dumps.isEmpty())
    }

    @Test
    fun `saving the review imports it, closes the scan and offers an undo`() = runTest {
        twoPages()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        val review = (state().phase as ScanPhase.Review).review
        // Both dateless: give the first one a date.
        viewModel.editTreatment(review.treatments[0].id, ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2026, 3, 14))
        advanceUntilIdle()

        viewModel.saveReview()
        advanceUntilIdle()

        assertFalse(state().isOpen)
        val event = daos.events.value.single()
        assertEquals(EventSource.SCAN, event.source)
        val message = viewModel.importMessage.value!!
        assertEquals(1, message.records)

        viewModel.undoImport(message)
        advanceUntilIdle()
        assertTrue(daos.events.value.isEmpty())
        assertNull(viewModel.importMessage.value)
    }

    @Test
    fun `a review from onboarding goes to its form instead of being saved`() = runTest {
        viewModel.open(ScanOrigin.ONBOARDING)
        viewModel.onPicked(listOf("content://a"))
        advanceUntilIdle()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        val review = (state().phase as ScanPhase.Review).review
        viewModel.editTreatment(review.treatments[0].id, ProcedureKind.VACCINE, "Nobivac Rabies", LocalDate.of(2026, 3, 14))
        advanceUntilIdle()
        val handOffs = mutableListOf<com.example.dogtracker.domain.passport.PassportReview>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { viewModel.handOffs.collect { handOffs += it } }

        viewModel.saveReview()
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 3, 14), handOffs.single().treatmentsToSave.single().date)
        assertTrue(daos.events.value.isEmpty())
        assertNull(viewModel.importMessage.value)
        assertFalse(state().isOpen)
    }

    @Test
    fun `without the model the review uses text recognition alone`() = runTest {
        twoPages()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()

        val phase = state().phase as ScanPhase.Review
        assertFalse(phase.handwritingRead)
        assertNull(phase.aiOffer)
        assertNull(phase.review.field(PassportField.NAME))
        assertTrue(handwriting.read.isEmpty())
    }

    @Test
    fun `an available model reads each page after text recognition`() = runTest {
        handwriting.status = AiStatus.AVAILABLE
        handwriting.gate = CompletableDeferred()
        twoPages()

        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertEquals(ScanPhase.ReadingHandwriting(0, 2), state().phase)

        handwriting.gate!!.complete(Unit)
        advanceUntilIdle()
        val phase = state().phase as ScanPhase.Review
        assertTrue(phase.handwritingRead)
        assertEquals("Арчи", phase.review.field(PassportField.NAME)?.value)
        // OCR's two undated Nobivac entries get the model's dates.
        assertEquals(listOf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2)), phase.review.treatments.map { it.date })
    }

    @Test
    fun `skipping the handwriting goes on with what was read so far`() = runTest {
        handwriting.status = AiStatus.AVAILABLE
        handwriting.gate = CompletableDeferred()
        twoPages()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()

        viewModel.skipHandwriting()
        advanceUntilIdle()

        val phase = state().phase as ScanPhase.Review
        assertFalse(phase.handwritingRead)
        assertTrue(handwriting.read.isEmpty())
    }

    @Test
    fun `a downloadable model is offered, downloaded on request, then used on a re-read`() = runTest {
        handwriting.status = AiStatus.DOWNLOADABLE
        twoPages()
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertEquals(AiOffer.Downloadable, (state().phase as ScanPhase.Review).aiOffer)

        viewModel.downloadModel()
        advanceUntilIdle()
        handwriting.downloads.emit(AiDownload.Progress(0.4f))
        advanceUntilIdle()
        assertEquals(AiOffer.Downloading(0.4f), (state().phase as ScanPhase.Review).aiOffer)
        handwriting.downloads.emit(AiDownload.Done)
        advanceUntilIdle()
        assertEquals(AiOffer.Ready, (state().phase as ScanPhase.Review).aiOffer)

        handwriting.status = AiStatus.AVAILABLE
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertTrue((state().phase as ScanPhase.Review).handwritingRead)
    }

    @Test
    fun `nothing to recognize without pages`() = runTest {
        viewModel.open(ScanOrigin.PET)
        viewModel.recognize(Lang.RU)
        advanceUntilIdle()
        assertEquals(ScanPhase.Pages, state().phase)
    }

    @Test
    fun `the camera permission request is remembered`() = runTest {
        advanceUntilIdle()
        assertFalse(state().cameraPermissionAsked)
        viewModel.onCameraPermissionAsked()
        advanceUntilIdle()
        assertTrue(state().cameraPermissionAsked)
    }
}
