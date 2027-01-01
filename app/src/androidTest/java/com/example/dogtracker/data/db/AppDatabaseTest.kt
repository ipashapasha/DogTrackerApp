package com.example.dogtracker.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {
    private val now = Instant.parse("2027-01-01T10:00:00Z")

    private lateinit var db: AppDatabase
    private lateinit var dogs: DogRepository
    private lateinit var events: EventRepository
    private lateinit var schedule: ScheduleRepository

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(InstrumentationRegistry.getInstrumentation().targetContext)
        dogs = DogRepository(db.dogDao())
        events = EventRepository(dogs, db.eventDao()) { now }
        schedule = ScheduleRepository(dogs, db.procedureTypeDao(), db.eventDao(), db.planDao()) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun seedCreatesUnnamedDogAndBuiltInProcedures() = runBlocking {
        val dog = dogs.observeDog().first()
        assertEquals("", dog.name)

        val types = db.procedureTypeDao().observeAll(dog.id).first()
        assertEquals(BuiltInProcedure.entries.toSet(), types.map { it.builtIn }.toSet())
        types.forEach {
            assertEquals(it.builtIn!!.defaultIntervalDays, it.intervalDays)
            assertEquals(emptyList<String>(), it.keywords)
        }
    }

    @Test
    fun markingDoneSetsNextDueDate() = runBlocking {
        val fleaTick = builtIn(BuiltInProcedure.FLEA_TICK)
        assertNull(dueDateOf(fleaTick))

        events.markProcedureDone(fleaTick.id, EventSource.TAP)

        assertEquals(LocalDate.of(2027, 1, 31), dueDateOf(fleaTick))
    }

    @Test
    fun eventClosesPlanAndDeletingItReopensPlan() = runBlocking {
        val vaccine = builtIn(BuiltInProcedure.VACCINE)
        schedule.addPlan(vaccine.id, LocalDate.of(2027, 3, 14))
        assertTrue(dueItemOf(vaccine).isPlanned)

        val eventId = events.markProcedureDone(vaccine.id, EventSource.TAP)
        val afterDone = dueItemOf(vaccine)
        assertFalse(afterDone.isPlanned)
        assertEquals(LocalDate.of(2028, 1, 1), afterDone.dueDate)

        events.deleteEvent(eventId)
        val afterUndo = dueItemOf(vaccine)
        assertTrue(afterUndo.isPlanned)
        assertEquals(LocalDate.of(2027, 3, 14), afterUndo.dueDate)
    }

    @Test
    fun latestEventPerTypeIsUsed() = runBlocking {
        val nails = builtIn(BuiltInProcedure.NAILS)
        events.markProcedureDone(nails.id, EventSource.TAP, at = Instant.parse("2026-12-01T10:00:00Z"))
        events.markProcedureDone(nails.id, EventSource.VOICE, at = Instant.parse("2026-12-20T10:00:00Z"))
        events.markProcedureDone(nails.id, EventSource.TAP, at = Instant.parse("2026-12-10T10:00:00Z"))

        assertEquals(LocalDate.of(2027, 1, 17), dueDateOf(nails))
    }

    @Test
    fun deletedEventIsRestoredWithTheSameIdAndItsPlans() = runBlocking {
        val vaccine = builtIn(BuiltInProcedure.VACCINE)
        schedule.addPlan(vaccine.id, LocalDate.of(2027, 3, 14))
        val id = events.markProcedureDone(vaccine.id, EventSource.VOICE)
        val event = db.eventDao().get(id)!!

        val deleted = events.deleteForUndo(event)
        assertNull(db.eventDao().get(id))
        assertTrue(dueItemOf(vaccine).isPlanned)

        events.restore(deleted)
        assertEquals(event, db.eventDao().get(id))
        assertFalse(dueItemOf(vaccine).isPlanned)
    }

    @Test
    fun editKeepsIdAndSetsEditedAt() = runBlocking {
        val nails = builtIn(BuiltInProcedure.NAILS)
        val id = events.markProcedureDone(nails.id, EventSource.TAP)

        events.update(db.eventDao().get(id)!!.copy(drug = "—", at = Instant.parse("2026-12-30T08:00:00Z")))

        val edited = db.eventDao().get(id)!!
        assertEquals(now, edited.editedAt)
        assertEquals(Instant.parse("2026-12-30T08:00:00Z"), edited.at)
        assertEquals(listOf(id), dogs.currentDogId().let { db.eventDao().observeAll(it).first().map { e -> e.id } })
    }

    private suspend fun builtIn(procedure: BuiltInProcedure): ProcedureType =
        db.procedureTypeDao().observeAll(dogs.currentDogId()).first().single { it.builtIn == procedure }

    private suspend fun dueItemOf(type: ProcedureType) =
        schedule.observeDueItems().first().single { it.procedureType.id == type.id }

    private suspend fun dueDateOf(type: ProcedureType) = dueItemOf(type).dueDate
}
