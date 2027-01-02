package com.example.dogtracker.widget

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class WidgetRefreshSchedulerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val workManager = WorkManager.getInstance(context)

    @Test
    fun theNightlyRedrawRunsJustAfterMidnight() {
        // 22:30 UTC: the next run is at 00:01, 91 minutes later.
        val scheduler = WidgetRefreshScheduler(context, { Instant.parse("2027-01-02T22:30:00Z") }, { ZoneOffset.UTC })
        try {
            scheduler.reschedule()
            val nightly = workManager.getWorkInfosForUniqueWork(WidgetRefreshScheduler.NIGHTLY_WORK).get()
                .single { it.state == WorkInfo.State.ENQUEUED }
            assertEquals(Duration.ofMinutes(91).toMillis(), nightly.initialDelayMillis)
        } finally {
            // Put the app's own nightly redraw back on the real clock.
            WidgetRefreshScheduler(context, Instant::now, java.time.ZoneId::systemDefault).reschedule()
        }
    }
}
