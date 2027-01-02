package com.example.dogtracker.ui.scan

import com.example.dogtracker.scan.PageSource
import com.example.dogtracker.scan.PageStore
import com.example.dogtracker.scan.ScanPage
import com.example.dogtracker.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
    private lateinit var viewModel: ScanViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        viewModel = ScanViewModel(store, settings)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun state() = viewModel.uiState.value

    private fun pageIds() = state().pages.map { it.id }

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

    @Test
    fun `the camera permission request is remembered`() = runTest {
        advanceUntilIdle()
        assertFalse(state().cameraPermissionAsked)
        viewModel.onCameraPermissionAsked()
        advanceUntilIdle()
        assertTrue(state().cameraPermissionAsked)
    }
}
