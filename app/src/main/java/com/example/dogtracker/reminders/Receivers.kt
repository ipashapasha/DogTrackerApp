package com.example.dogtracker.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.db.EventSource
import kotlinx.coroutines.launch

/** "Отметить" action on a reminder: records the procedure like a tap on the Today screen. */
class MarkDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val procedureTypeId = intent.getLongExtra(EXTRA_PROCEDURE_TYPE_ID, -1)
        if (procedureTypeId < 0) return
        val container = (context.applicationContext as DogTrackerApplication).container
        val pending = goAsync()
        container.applicationScope.launch {
            try {
                container.eventRepository.markProcedureDone(procedureTypeId, EventSource.TAP)
                container.reminderNotifier.cancel(procedureTypeId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_PROCEDURE_TYPE_ID = "procedureTypeId"

        fun intent(context: Context, procedureTypeId: Long): Intent =
            Intent(context, MarkDoneReceiver::class.java).putExtra(EXTRA_PROCEDURE_TYPE_ID, procedureTypeId)
    }
}

/** "Через час" action on a reminder: hides it and shows it again in an hour if still due. */
class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val procedureTypeId = intent.getLongExtra(EXTRA_PROCEDURE_TYPE_ID, -1)
        if (procedureTypeId < 0) return
        val container = (context.applicationContext as DogTrackerApplication).container
        container.reminderNotifier.cancel(procedureTypeId)
        container.reminderScheduler.snooze(procedureTypeId)
    }

    companion object {
        private const val EXTRA_PROCEDURE_TYPE_ID = "procedureTypeId"

        fun intent(context: Context, procedureTypeId: Long): Intent =
            Intent(context, SnoozeReceiver::class.java).putExtra(EXTRA_PROCEDURE_TYPE_ID, procedureTypeId)
    }
}

/** Moves the daily check to the new local 10:00, and the widgets to the new day, when the clock or time zone changes. */
class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                val container = (context.applicationContext as DogTrackerApplication).container
                container.reminderScheduler.reschedule()
                // "Today" may be another day now.
                container.widgetRefreshScheduler.reschedule()
            }
        }
    }
}
