package com.example.dogtracker.data.backup

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.data.PhotoStore
import com.example.dogtracker.data.db.AppDatabase
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2027-01-01T10:00:00Z")
    private val photos = PhotoStore(context)
    private val file = File(context.cacheDir, "backup-test.json")
    private val createdPhotos = mutableListOf<String>()

    private lateinit var source: AppDatabase
    private lateinit var target: AppDatabase

    @Before
    fun setUp() {
        source = AppDatabase.buildInMemory(context)
        target = AppDatabase.buildInMemory(context)
    }

    @After
    fun tearDown() = runBlocking {
        source.close()
        target.close()
        file.delete()
        createdPhotos.forEach { photos.delete(it) }
    }

    private fun repository(db: AppDatabase) = BackupRepository(context.contentResolver, db.backupDao(), photos) { now }

    @Test
    fun exportThenRestoreGivesTheSameRecordsAndPhoto() = runBlocking {
        val dogs = DogRepository(source.dogDao())
        val events = EventRepository(dogs, source.eventDao()) { now }
        val photo = photos.saveBytes(byteArrayOf(1, 2, 3)).also { createdPhotos += it }
        dogs.updateDog(dogs.observeDog().first().copy(name = "Арчи", photoUri = photo))
        val nails = source.procedureTypeDao().observeAll(dogs.currentDogId()).first().first()
        events.markProcedureDone(nails.id, EventSource.VOICE)
        events.addWeight(18_600, EventSource.TEXT)

        repository(source).export(Uri.fromFile(file).toString())
        repository(target).import(Uri.fromFile(file).toString())

        val restoredDog = target.backupDao().dogs().single()
        createdPhotos += restoredDog.photoUri!!
        assertEquals("Арчи", restoredDog.name)
        assertArrayEquals(byteArrayOf(1, 2, 3), photos.file(restoredDog.photoUri!!).readBytes())
        assertEquals(source.backupDao().events(), target.backupDao().events())
        assertEquals(source.backupDao().procedureTypes(), target.backupDao().procedureTypes())
    }

    @Test
    fun aForeignFileIsRejectedAndNothingChanges() = runBlocking {
        file.writeText("""{"not": "a backup"}""")
        val before = target.backupDao().dogs()

        try {
            repository(target).import(Uri.fromFile(file).toString())
            fail("expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(!e.newerVersion)
        }
        assertEquals(before, target.backupDao().dogs())
    }

    /** A file saved by the first release: the old format name, none of the fields added since. */
    @Test
    fun aBackupFromTheFirstReleaseStillRestores() = runBlocking {
        file.writeText(
            """
            {
              "format": "dogtracker-backup",
              "version": 1,
              "exportedAt": 1767225600000,
              "dogs": [{ "id": 1, "name": "Арчи", "breed": "бордер-колли", "birthDate": "2023-03-01" }],
              "procedureTypes": [
                { "id": 1, "dogId": 1, "builtIn": "DEWORM", "intervalDays": 90, "keywords": [] },
                { "id": 2, "dogId": 1, "name": "Уши", "intervalDays": 14, "keywords": ["уши"] }
              ],
              "events": [
                { "id": 10, "dogId": 1, "kind": "PROCEDURE", "procedureTypeId": 1, "at": 1767225600000, "drug": "Мильбемакс", "source": "VOICE", "createdAt": 1767225600000 }
              ],
              "plans": [{ "id": 5, "dogId": 1, "procedureTypeId": 2, "dueDate": "2027-02-01" }]
            }
            """.trimIndent(),
        )

        repository(target).import(Uri.fromFile(file).toString())

        val dog = target.backupDao().dogs().single()
        assertEquals("Арчи", dog.name)
        assertEquals(LocalDate.of(2023, 3, 1), dog.birthDate)
        assertTrue(dog.birthDayKnown)
        val types = target.backupDao().procedureTypes()
        // Categories and emoji weren't in the file: the built-in's own, and care with its paw for the custom one.
        assertEquals(listOf(CareCategory.MEDS, CareCategory.CARE), types.map { it.category })
        assertEquals(listOf("🪱", "🐾"), types.map { it.displayEmoji })
        assertEquals("Мильбемакс", target.backupDao().events().single().drug)
        assertEquals(LocalDate.of(2027, 2, 1), target.backupDao().plans().single().dueDate)
    }
}
