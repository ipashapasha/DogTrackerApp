package com.example.dogtracker.ui

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Where a home screen widget sends the app (docs/widgets). The widgets start MainActivity with an
 * explicit intent carrying one of these as data; nothing else in the app reads `telltail://` links.
 */
sealed interface AppLink {
    /** "Слушаю": the voice sheet, through the usual microphone permission flow. */
    data object Voice : AppLink

    /** Today, optionally with its calendar in month view. [eventId] (a procedure) is informational. */
    data class Today(val monthView: Boolean = false, val eventId: Long? = null) : AppLink

    /** The timeline at [date]. */
    data class History(val date: LocalDate) : AppLink

    companion object {
        private const val SCHEME = "telltail://"

        /** Null for anything that isn't one of the app's own links. */
        fun parse(link: String?): AppLink? {
            if (link == null || !link.startsWith(SCHEME)) return null
            val rest = link.removePrefix(SCHEME)
            val host = rest.substringBefore('?').trimEnd('/')
            val query = rest.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
                it.substringBefore('=') to it.substringAfter('=', "")
            }
            return when (host) {
                "voice" -> Voice
                "today" -> Today(monthView = query["view"] == "month", eventId = query["event"]?.toLongOrNull())
                "history" -> query["date"]?.let { date ->
                    try {
                        History(LocalDate.parse(date))
                    } catch (e: DateTimeParseException) {
                        null
                    }
                }
                else -> null
            }
        }
    }
}
