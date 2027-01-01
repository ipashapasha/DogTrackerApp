package com.example.dogtracker.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.dogtracker.data.repo.ScheduleRepository
import java.time.Instant
import java.time.ZoneId

/**
 * The daily check: posts a reminder for each procedure that is due today or overdue,
 * then schedules itself for the next ~10:00 (unless it was started manually from the debug button).
 */
class DailyReminderWorker(
    context: Context,
    params: WorkerParameters,
    private val scheduleRepository: ScheduleRepository,
    private val notifier: ReminderNotifier,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
    private val scheduleNext: () -> Unit,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        try {
            val now = now()
            val zone = zone()
            val today = now.atZone(zone).toLocalDate()
            // Without permission nothing is marked as reminded, so reminders start as soon as it's granted.
            if (notifier.canPost()) {
                val due = ReminderSelector.select(
                    scheduleRepository.currentDueItems(),
                    today,
                    zone,
                    ignoreAlreadyReminded = manual,
                )
                due.forEach { notifier.show(it, today) }
                if (due.isNotEmpty()) {
                    scheduleRepository.markReminded(due.map { it.procedureType.id }, now)
                }
            }
        } finally {
            if (!manual) scheduleNext()
        }
        return Result.success()
    }

    companion object {
        /** Set by the debug "run now" button: remind even if already reminded today, don't reschedule. */
        const val KEY_MANUAL = "manual"
    }
}
