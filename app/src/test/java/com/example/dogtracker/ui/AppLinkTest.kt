package com.example.dogtracker.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AppLinkTest {
    @Test
    fun `the widgets' links are understood`() {
        assertEquals(AppLink.Voice, AppLink.parse("telltail://voice"))
        assertEquals(AppLink.Today(), AppLink.parse("telltail://today"))
        assertEquals(AppLink.Today(eventId = 12), AppLink.parse("telltail://today?event=12"))
        assertEquals(AppLink.Today(monthView = true), AppLink.parse("telltail://today?view=month"))
        assertEquals(AppLink.History(LocalDate.of(2027, 1, 5)), AppLink.parse("telltail://history?date=2027-01-05"))
    }

    @Test
    fun `anything else is ignored`() {
        assertNull(AppLink.parse(null))
        assertNull(AppLink.parse("https://example.com/voice"))
        assertNull(AppLink.parse("telltail://settings"))
        assertNull(AppLink.parse("telltail://history"))
        assertNull(AppLink.parse("telltail://history?date=yesterday"))
        // A bad event id still opens Today.
        assertEquals(AppLink.Today(eventId = null), AppLink.parse("telltail://today?event=abc"))
    }
}
