package com.example.dogtracker.reminders

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Keeps one self-rescheduling one-time request per day instead of a 24 h periodic one,
 * which would drift away from 10:00. No exact alarms: minute precision isn't needed.
 */
class ReminderScheduler(
    private val context: Context,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    private val workManager get() = WorkManager.getInstance(context)

    /** On app start: only make sure the check is scheduled. REPLACE here could cancel a run Doze delayed. */
    fun ensureScheduled() = enqueueDaily(ExistingWorkPolicy.KEEP)

    /** After a time or time zone change: recompute the delay to the new local 10:00. */
    fun reschedule() = enqueueDaily(ExistingWorkPolicy.REPLACE)

    /** From the running worker: REPLACE would cancel the worker itself, so chain the next run after it. */
    fun scheduleNext() = enqueueDaily(ExistingWorkPolicy.APPEND_OR_REPLACE)

    /** Debug builds: run the check immediately, outside the daily chain. */
    fun runNow() {
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInputData(workDataOf(DailyReminderWorker.KEY_MANUAL to true))
            .build()
        workManager.enqueueUniqueWork(RUN_NOW_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * "Через час" on a reminder: shows it again after [SNOOZE], if still due. A second snooze of
     * the same procedure replaces the first. Approximate, like the daily check (no exact alarms).
     */
    fun snooze(procedureTypeId: Long) {
        val request = OneTimeWorkRequestBuilder<SnoozedReminderWorker>()
            .setInitialDelay(SNOOZE)
            .setInputData(workDataOf(SnoozedReminderWorker.KEY_PROCEDURE_TYPE_ID to procedureTypeId))
            .build()
        workManager.enqueueUniqueWork(snoozeWork(procedureTypeId), ExistingWorkPolicy.REPLACE, request)
    }

    private fun enqueueDaily(policy: ExistingWorkPolicy) {
        val delay = delayUntilNextRun(now().atZone(zone()))
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInitialDelay(delay)
            .build()
        workManager.enqueueUniqueWork(DAILY_WORK, policy, request)
    }

    companion object {
        const val DAILY_WORK = "daily-reminder"
        const val RUN_NOW_WORK = "reminder-run-now"

        val SNOOZE: Duration = Duration.ofHours(1)

        fun snoozeWork(procedureTypeId: Long) = "reminder-snooze-$procedureTypeId"
    }
}
