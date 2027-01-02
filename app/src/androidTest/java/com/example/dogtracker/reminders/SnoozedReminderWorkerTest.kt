package com.example.dogtracker.reminders

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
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
class SnoozedReminderWorkerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2027-01-10T11:00:00Z")

    private lateinit var db: AppDatabase
    private lateinit var events: EventRepository
    private lateinit var schedule: ScheduleRepository
    private val shown = mutableListOf<DueItem>()
    private var allowed = true
    private val notifier = object : ReminderNotifier {
        override fun canPost() = allowed
        override fun show(item: DueItem, today: LocalDate) {
            shown += item
        }
        override fun cancel(procedureTypeId: Long) = Unit
    }

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context)
        val dogs = DogRepository(db.dogDao())
        events = EventRepository(dogs, db.eventDao()) { now }
        schedule = ScheduleRepository(dogs, db.procedureTypeDao(), db.eventDao(), db.planDao()) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = db.close()

    private fun worker(procedureTypeId: Long): SnoozedReminderWorker =
        TestListenableWorkerBuilder<SnoozedReminderWorker>(context)
            .setInputData(workDataOf(SnoozedReminderWorker.KEY_PROCEDURE_TYPE_ID to procedureTypeId))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                    SnoozedReminderWorker(appContext, workerParameters, schedule, notifier, { now }, { ZoneOffset.UTC })
            })
            .build()

    private suspend fun typeId(procedure: BuiltInProcedure): Long =
        schedule.observeDueItems().first().single { it.procedureType.builtIn == procedure }.procedureType.id

    @Test
    fun aStillDueProcedureIsRemindedAgain() = runBlocking {
        val fleas = typeId(BuiltInProcedure.FLEA_TICK)
        events.markProcedureDone(fleas, EventSource.TAP, at = now.minusSeconds(40L * 86_400))

        assertEquals(ListenableWorker.Result.success(), worker(fleas).doWork())
        assertEquals(listOf(fleas), shown.map { it.procedureType.id })
    }

    @Test
    fun aProcedureDoneMeanwhileIsNotReminded() = runBlocking {
        val fleas = typeId(BuiltInProcedure.FLEA_TICK)
        events.markProcedureDone(fleas, EventSource.TAP, at = now.minusSeconds(40L * 86_400))
        // Marked in the app during the hour.
        events.markProcedureDone(fleas, EventSource.TAP, at = now.minusSeconds(600))

        worker(fleas).doWork()
        assertEquals(emptyList<DueItem>(), shown)
    }

    @Test
    fun withoutPermissionNothingIsShown() = runBlocking {
        val fleas = typeId(BuiltInProcedure.FLEA_TICK)
        events.markProcedureDone(fleas, EventSource.TAP, at = now.minusSeconds(40L * 86_400))
        allowed = false

        worker(fleas).doWork()
        assertEquals(emptyList<DueItem>(), shown)
    }

    @Test
    fun snoozingSchedulesOneRunAnHourLaterPerProcedure() {
        val scheduler = ReminderScheduler(context, { now }, { ZoneOffset.UTC })
        val workManager = WorkManager.getInstance(context)
        val name = ReminderScheduler.snoozeWork(TEST_TYPE_ID)
        try {
            scheduler.snooze(TEST_TYPE_ID)
            // Snoozing again replaces the first one.
            scheduler.snooze(TEST_TYPE_ID)

            val work = workManager.getWorkInfosForUniqueWork(name).get().filter { it.state == WorkInfo.State.ENQUEUED }
            assertEquals(1, work.size)
            assertEquals(ReminderScheduler.SNOOZE.toMillis(), work.single().initialDelayMillis)
        } finally {
            workManager.cancelUniqueWork(name).result.get()
        }
    }

    private companion object {
        /** Not a real procedure: the snooze enqueued here is cancelled right after. */
        const val TEST_TYPE_ID = 9_999L
    }
}
