package com.example.dogtracker.reminders

import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.repo.EventRepository

/** What a reminder's buttons do; the receivers only read which procedure was tapped. */
class ReminderActions(
    private val eventRepository: EventRepository,
    private val notifier: ReminderNotifier,
    private val scheduleSnooze: (procedureTypeId: Long) -> Unit,
) {
    /** "Отметить": records the procedure like a tap on the Today screen, then clears the reminder. */
    suspend fun markDone(procedureTypeId: Long) {
        eventRepository.markProcedureDone(procedureTypeId, EventSource.TAP)
        notifier.cancel(procedureTypeId)
    }

    /** "Через час": hides the reminder; it comes back in an hour if the procedure is still due. */
    fun snooze(procedureTypeId: Long) {
        notifier.cancel(procedureTypeId)
        scheduleSnooze(procedureTypeId)
    }
}
