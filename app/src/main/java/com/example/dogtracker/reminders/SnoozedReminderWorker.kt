package com.example.dogtracker.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.dogtracker.data.repo.ScheduleRepository
import java.time.Instant
import java.time.ZoneId

/**
 * A reminder put off with "Через час": shows it again, unless the procedure was done meanwhile
 * (or is no longer due, e.g. its interval changed). Not limited to once a day: the user asked for it.
 */
class SnoozedReminderWorker(
    context: Context,
    params: WorkerParameters,
    private val scheduleRepository: ScheduleRepository,
    private val notifier: ReminderNotifier,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val procedureTypeId = inputData.getLong(KEY_PROCEDURE_TYPE_ID, -1)
        if (procedureTypeId < 0 || !notifier.canPost()) return Result.success()
        val today = now().atZone(zone()).toLocalDate()
        val item = scheduleRepository.currentDueItems().firstOrNull { it.procedureType.id == procedureTypeId }
        val due = item?.dueDate
        if (due != null && !due.isAfter(today)) notifier.show(item, today)
        return Result.success()
    }

    companion object {
        const val KEY_PROCEDURE_TYPE_ID = "procedureTypeId"
    }
}
