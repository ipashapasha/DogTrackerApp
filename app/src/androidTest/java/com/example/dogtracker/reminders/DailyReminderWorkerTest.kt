package com.example.dogtracker.reminders

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.example.dogtracker.data.db.AppDatabase
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class DailyReminderWorkerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private var now = Instant.parse("2027-01-10T10:00:00Z")

    private lateinit var db: AppDatabase
    private lateinit var events: EventRepository
    private lateinit var schedule: ScheduleRepository
    private val notifier = RecordingNotifier()
    private var scheduledNext = 0

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context)
        val dogs = DogRepository(db.dogDao())
        events = EventRepository(dogs, db.eventDao()) { now }
        schedule = ScheduleRepository(dogs, db.procedureTypeDao(), db.eventDao(), db.planDao()) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun remindsDueProceduresOncePerDayAndSchedulesNext() = runBlocking {
        // Fleas done 40 days ago (due 10 days ago), bath done yesterday (due in 20 days).
        events.markProcedureDone(typeId(BuiltInProcedure.FLEA_TICK), EventSource.TAP, at = now.minusSeconds(40L * 86_400))
        events.markProcedureDone(typeId(BuiltInProcedure.BATH), EventSource.TAP, at = now.minusSeconds(86_400))

        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(listOf(BuiltInProcedure.FLEA_TICK), notifier.shown.map { it.procedureType.builtIn })
        assertEquals(1, scheduledNext)

        // A second run the same day (e.g. the chain restarted) doesn't repeat the reminder.
        notifier.shown.clear()
        worker().doWork()
        assertEquals(emptyList<DueItem>(), notifier.shown)

        // Next day it's still overdue, so it's reminded again.
        now = now.plusSeconds(86_400)
        worker().doWork()
        assertEquals(listOf(BuiltInProcedure.FLEA_TICK), notifier.shown.map { it.procedureType.builtIn })
    }

    @Test
    fun withoutPermissionNothingIsShownOrMarked() = runBlocking {
        events.markProcedureDone(typeId(BuiltInProcedure.NAILS), EventSource.TAP, at = now.minusSeconds(30L * 86_400))
        notifier.allowed = false

        worker().doWork()
        assertEquals(emptyList<DueItem>(), notifier.shown)
        assertEquals(1, scheduledNext)

        // Once allowed, the same day's run still reminds because nothing was marked as reminded.
        notifier.allowed = true
        worker().doWork()
        assertEquals(listOf(BuiltInProcedure.NAILS), notifier.shown.map { it.procedureType.builtIn })
    }

    @Test
    fun manualRunIgnoresTodaysReminderAndDoesNotReschedule() = runBlocking {
        events.markProcedureDone(typeId(BuiltInProcedure.DEWORM), EventSource.TAP, at = now.minusSeconds(95L * 86_400))
        worker().doWork()
        notifier.shown.clear()
        scheduledNext = 0

        worker(manual = true).doWork()
        assertEquals(listOf(BuiltInProcedure.DEWORM), notifier.shown.map { it.procedureType.builtIn })
        assertEquals(0, scheduledNext)
    }

    private fun worker(manual: Boolean = false): DailyReminderWorker =
        TestListenableWorkerBuilder<DailyReminderWorker>(context)
            .setInputData(workDataOf(DailyReminderWorker.KEY_MANUAL to manual))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                    DailyReminderWorker(appContext, workerParameters, schedule, notifier, { now }, { ZoneOffset.UTC }) {
                        scheduledNext++
                    }
            })
            .build()

    private suspend fun typeId(procedure: BuiltInProcedure): Long =
        schedule.observeDueItems().first().single { it.procedureType.builtIn == procedure }.procedureType.id

    private class RecordingNotifier : ReminderNotifier {
        var allowed = true
        val shown = mutableListOf<DueItem>()
        override fun canPost() = allowed
        override fun show(item: DueItem, today: LocalDate) {
            shown += item
        }
        override fun cancel(procedureTypeId: Long) = Unit
    }
}
