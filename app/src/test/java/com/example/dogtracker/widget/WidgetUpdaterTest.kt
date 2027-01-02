package com.example.dogtracker.widget

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WidgetUpdaterTest {
    private val changes = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val date = MutableStateFlow(LocalDate.of(2027, 1, 2))
    private var redraws = 0

    /** Past the debounce; background work only moves with the clock (advanceUntilIdle skips it). */
    private fun TestScope.settle() {
        advanceTimeBy(1_000)
        runCurrent()
    }

    private fun TestScope.start(): WidgetUpdater =
        WidgetUpdater(changes, date, backgroundScope, redraw = { redraws++ }).also {
            it.start()
            runCurrent()
        }

    @Test
    fun `the widgets are redrawn once at start`() = runTest {
        start()
        settle()
        assertEquals(1, redraws)
    }

    @Test
    fun `several writes in a row make one redraw`() = runTest {
        start()
        settle()

        // A phrase that saves three records.
        repeat(3) {
            changes.emit(Unit)
            advanceTimeBy(100)
        }
        settle()

        assertEquals(2, redraws)
    }

    @Test
    fun `a new day and a language switch redraw too`() = runTest {
        val updater = start()
        settle()

        date.value = date.value.plusDays(1)
        settle()
        assertEquals(2, redraws)

        updater.redrawNow()
        settle()
        assertEquals(3, redraws)
    }

    @Test
    fun `nothing is redrawn while nothing changes`() = runTest {
        start()
        settle()
        advanceTimeBy(60 * 60 * 1000L)
        assertEquals(1, redraws)
    }
}
