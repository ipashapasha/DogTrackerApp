package com.example.dogtracker.reminders

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.testing.FakeDaos
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ReminderActionsTest {
    private val daos = FakeDaos().apply {
        types.value = listOf(ProcedureType(id = 3, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28))
    }
    private val now = Instant.parse("2027-01-02T10:05:00Z")
    private val cancelled = mutableListOf<Long>()
    private val snoozed = mutableListOf<Long>()
    private val notifier = object : ReminderNotifier {
        override fun canPost() = true
        override fun show(item: DueItem, today: LocalDate) = Unit
        override fun cancel(procedureTypeId: Long) {
            cancelled += procedureTypeId
        }
    }
    private val actions = ReminderActions(EventRepository(DogRepository(daos.dogDao), daos.eventDao) { now }, notifier) { snoozed += it }

    @Test
    fun `mark done records the procedure like a tap and clears the reminder`() = runTest {
        actions.markDone(3)

        val event = daos.events.value.single()
        assertEquals(EventKind.PROCEDURE, event.kind)
        assertEquals(3L, event.procedureTypeId)
        assertEquals(EventSource.TAP, event.source)
        assertEquals(now, event.at)
        assertEquals(listOf(3L), cancelled)
        assertTrue(snoozed.isEmpty())
    }

    @Test
    fun `snooze hides the reminder and asks for it again later, recording nothing`() {
        actions.snooze(3)

        assertEquals(listOf(3L), cancelled)
        assertEquals(listOf(3L), snoozed)
        assertTrue(daos.events.value.isEmpty())
    }
}
