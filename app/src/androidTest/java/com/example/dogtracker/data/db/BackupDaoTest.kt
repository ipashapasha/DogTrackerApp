package com.example.dogtracker.data.db

import android.database.SQLException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class BackupDaoTest {
    private lateinit var db: AppDatabase
    private val now = Instant.parse("2027-01-01T10:00:00Z")

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    @After
    fun tearDown() = db.close()

    private val dog = Dog(id = 5, name = "Бим")
    private val type = ProcedureType(id = 50, dogId = 5, builtIn = BuiltInProcedure.NAILS, intervalDays = 28)
    private val event = Event(id = 500, dogId = 5, kind = EventKind.PROCEDURE, procedureTypeId = 50, at = now, source = EventSource.TAP, createdAt = now)
    private val plan = Plan(id = 9, dogId = 5, procedureTypeId = 50, dueDate = LocalDate.of(2027, 2, 1), doneEventId = 500)

    @Test
    fun replaceAllSwapsTheSeededDataForTheBackup() = runBlocking {
        val dao = db.backupDao()
        dao.dogs() // opens the database, which seeds the default dog and procedures

        dao.replaceAll(listOf(dog), listOf(type), listOf(event), listOf(plan))

        assertEquals(listOf(dog), dao.dogs())
        assertEquals(listOf(type), dao.procedureTypes())
        assertEquals(listOf(event), dao.events())
        assertEquals(listOf(plan), dao.plans())
    }

    @Test
    fun brokenReferencesLeaveTheCurrentDataUntouched() = runBlocking {
        val dao = db.backupDao()
        val before = dao.dogs() to dao.procedureTypes()

        try {
            // The event points at a procedure type that isn't in the file.
            dao.replaceAll(listOf(dog), emptyList(), listOf(event), emptyList())
            fail("expected a constraint failure")
        } catch (expected: SQLException) {
        }

        assertEquals(before, dao.dogs() to dao.procedureTypes())
    }
}
