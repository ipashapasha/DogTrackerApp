package com.example.dogtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalWordingTest {
    @Test
    fun `the built-in intervals read like the mockup`() {
        assertEquals(IntervalWording.Days(30), intervalWording(30))
        assertEquals(IntervalWording.Months(3), intervalWording(90))
        assertEquals(IntervalWording.Year, intervalWording(365))
        assertEquals(IntervalWording.Weeks(4), intervalWording(28))
        assertEquals(IntervalWording.Weeks(3), intervalWording(21))
    }

    @Test
    fun `one day and one week have their own words`() {
        assertEquals(IntervalWording.Day, intervalWording(1))
        assertEquals(IntervalWording.Week, intervalWording(7))
    }

    @Test
    fun `weeks up to eight, months from two, days otherwise`() {
        assertEquals(IntervalWording.Weeks(8), intervalWording(56))
        // Nine weeks is neither a round number of weeks in the design nor whole months.
        assertEquals(IntervalWording.Days(63), intervalWording(63))
        assertEquals(IntervalWording.Months(2), intervalWording(60))
        assertEquals(IntervalWording.Months(12), intervalWording(360))
        assertEquals(IntervalWording.Days(45), intervalWording(45))
        assertEquals(IntervalWording.Days(366), intervalWording(366))
    }
}
