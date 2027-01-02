package com.example.dogtracker.reminders

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.example.dogtracker.di.AppContainer

/** Builds workers with their dependencies from the [AppContainer] (WorkManager is initialized on demand). */
class AppWorkerFactory(private val container: AppContainer) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        DailyReminderWorker::class.java.name -> DailyReminderWorker(
            appContext,
            workerParameters,
            container.scheduleRepository,
            container.reminderNotifier,
            container.now,
            container.zone,
            container.reminderScheduler::scheduleNext,
        )
        SnoozedReminderWorker::class.java.name -> SnoozedReminderWorker(
            appContext,
            workerParameters,
            container.scheduleRepository,
            container.reminderNotifier,
            container.now,
            container.zone,
        )
        else -> null
    }
}
