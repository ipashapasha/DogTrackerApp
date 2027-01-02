package com.example.dogtracker.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.dogtracker.reminders.delayUntilNextRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Whether any of the app's widgets is on a home screen. */
fun hasWidgets(context: Context): Boolean {
    val manager = AppWidgetManager.getInstance(context)
    return listOf(NextEventWidgetReceiver::class.java, CalendarWidgetReceiver::class.java).any { receiver ->
        manager.getAppWidgetIds(ComponentName(context, receiver)).isNotEmpty()
    }
}

/** Redraws both home screen widgets with fresh data; nothing at all when none is placed. */
suspend fun updateWidgets(context: Context) {
    if (!hasWidgets(context)) return
    NextEventWidget().updateAll(context)
    CalendarWidget().updateAll(context)
}

/**
 * Keeps the widgets current while the app's process runs: after every write to the tables they
 * read ([changes]), when the day changes, and when [redrawNow] is asked (a language switch). Its
 * first emission also refreshes them at process start, e.g. after an app update, when they'd
 * otherwise wait on a loading placeholder.
 */
class WidgetUpdater(
    private val changes: Flow<Unit>,
    private val currentDate: Flow<LocalDate>,
    private val scope: CoroutineScope,
    private val redraw: suspend () -> Unit,
) {
    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            merge(combine(changes, currentDate) { _, _ -> }, requests)
                // A phrase can save several records at once: one redraw for all of them.
                .debounce(DEBOUNCE_MILLIS)
                .collect { redraw() }
        }
    }

    fun redrawNow() {
        requests.tryEmit(Unit)
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 500L
    }
}

/**
 * Redraws the widgets just after local midnight even if the app's process isn't running, so
 * "today" and the two weeks move on (Android doesn't deliver ACTION_DATE_CHANGED to a manifest
 * receiver). Chains itself like the daily reminder check; no exact alarms.
 */
class WidgetRefreshScheduler(
    private val context: Context,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    private val workManager get() = WorkManager.getInstance(context)

    fun ensureScheduled() = enqueue(ExistingWorkPolicy.KEEP)

    /** After a time or time zone change: redraw now and move the nightly run to the new midnight. */
    fun reschedule() {
        workManager.enqueueUniqueWork(
            NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInputData(workDataOf(WidgetRefreshWorker.KEY_ONCE to true)).build(),
        )
        enqueue(ExistingWorkPolicy.REPLACE)
    }

    /** From the running worker: chain the next night after it. */
    fun scheduleNext() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun enqueue(policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setInitialDelay(delayUntilNextRun(now().atZone(zone()), REFRESH_TIME))
            .build()
        workManager.enqueueUniqueWork(NIGHTLY_WORK, policy, request)
    }

    companion object {
        const val NIGHTLY_WORK = "widget-refresh"
        const val NOW_WORK = "widget-refresh-now"

        /** A minute past midnight, safely in the new day. */
        val REFRESH_TIME: LocalTime = LocalTime.of(0, 1)
    }
}

class WidgetRefreshWorker(
    context: Context,
    params: WorkerParameters,
    private val scheduleNext: () -> Unit,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            updateWidgets(applicationContext)
        } finally {
            if (!inputData.getBoolean(KEY_ONCE, false)) scheduleNext()
        }
        return Result.success()
    }

    companion object {
        /** A one-off redraw (after a time change) that doesn't chain another night. */
        const val KEY_ONCE = "once"
    }
}
