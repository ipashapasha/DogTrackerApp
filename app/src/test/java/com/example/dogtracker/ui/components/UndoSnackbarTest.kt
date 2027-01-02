package com.example.dogtracker.ui.components

import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UndoSnackbarTest {
    private val host = SnackbarHostState()

    @Test
    fun `undo tapped in time is reported`() = runTest {
        val result = async { host.showUndo("Записал: купание", "Отменить", accessibilityManager = null) }
        runCurrent()
        assertEquals("Отменить", host.currentSnackbarData?.visuals?.actionLabel)

        advanceTimeBy(UNDO_TIMEOUT_MILLIS - 1)
        host.currentSnackbarData!!.performAction()

        assertTrue(result.await())
    }

    @Test
    fun `after five seconds the snackbar goes away as not undone`() = runTest {
        val result = async { host.showUndo("Записал: купание", "Отменить", accessibilityManager = null) }
        runCurrent()

        advanceTimeBy(UNDO_TIMEOUT_MILLIS + 1)

        assertFalse(result.await())
        assertNull(host.currentSnackbarData)
    }
}
