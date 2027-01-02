package com.example.dogtracker.data.repo

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class DateTickerTest {
    private val start = Instant.parse("2027-01-02T23:59:00Z")
    private var zone: ZoneId = ZoneOffset.UTC

    /** The clock follows the test's virtual time. */
    private fun TestScope.dates(): MutableList<LocalDate> {
        val dates = mutableListOf<LocalDate>()
        backgroundScope.launch {
            dateTicker({ start.plusMillis(testScheduler.currentTime) }, { zone }).collect { dates += it }
        }
        runCurrent()
        return dates
    }

    @Test
    fun `today, then the next day right after midnight`() = runTest {
        val dates = dates()
        assertEquals(listOf(LocalDate.of(2027, 1, 2)), dates)

        advanceTimeBy(61_000)
        assertEquals(listOf(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 3)), dates)
    }

    @Test
    fun `the hourly recheck doesn't repeat the same day`() = runTest {
        val dates = dates()
        advanceTimeBy(61_000)
        // A whole day of hourly rechecks: still one date per day.
        advanceTimeBy(23 * 60 * 60 * 1000L)
        assertEquals(listOf(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 3)), dates)
    }

    @Test
    fun `a time zone change shows within the hour`() = runTest {
        val dates = dates()
        advanceTimeBy(61_000)
        // 00:01 on 3 Jan in UTC is still 2 Jan in New York.
        zone = ZoneId.of("America/New_York")
        advanceTimeBy(60 * 60 * 1000L + 1)
        assertEquals(LocalDate.of(2027, 1, 2), dates.last())
    }
}
