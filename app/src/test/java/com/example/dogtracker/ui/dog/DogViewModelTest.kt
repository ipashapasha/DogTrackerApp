package com.example.dogtracker.ui.dog

import com.example.dogtracker.data.PhotoFiles
import com.example.dogtracker.data.backup.BackupFormatException
import com.example.dogtracker.data.backup.Backups
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.testing.FakeDaos
import com.example.dogtracker.ui.history.WeightChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class DogViewModelTest {
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val today = LocalDate.of(2027, 1, 1)
    private val daos = FakeDaos()
    private val deletedPhotos = mutableListOf<String>()
    private var photoFails = false
    private val photos = object : PhotoFiles {
        override suspend fun import(uri: String) = if (photoFails) throw SecurityException("grant revoked") else "new.jpg"
        override suspend fun delete(name: String) {
            deletedPhotos += name
        }
    }
    private var backupError: Exception? = null
    private val backups = object : Backups {
        override suspend fun export(uri: String) {
            backupError?.let { throw it }
        }

        override suspend fun import(uri: String) {
            backupError?.let { throw it }
        }
    }
    private lateinit var viewModel: DogViewModel

    private fun weight(id: Long, date: String, grams: Int) = Event(
        id = id, dogId = 1, kind = EventKind.WEIGHT, at = Instant.parse("${date}T10:00:00Z"),
        weightGrams = grams, source = EventSource.VOICE, createdAt = now,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        daos.dogs.value = listOf(Dog(id = 1, name = "Арчи", photoUri = "old.jpg"))
        daos.types.value = listOf(ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21))
        daos.events.value = listOf(
            weight(1, "2025-12-01", 15_000), // more than a year ago: not on the chart
            weight(2, "2026-11-30", 18_400),
            weight(3, "2026-12-31", 18_600),
        )
        val dogs = DogRepository(daos.dogDao)
        viewModel = DogViewModel(
            dogs,
            EventRepository(dogs, daos.eventDao) { now },
            RecordRepository(dogs, daos.procedureTypeDao, daos.eventDao, { now }, { ZoneOffset.UTC }),
            ScheduleRepository(dogs, daos.procedureTypeDao, daos.eventDao, daos.planDao) { ZoneOffset.UTC },
            photos,
            backups,
            flowOf(today),
        ) { ZoneOffset.UTC }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun state() = viewModel.uiState.value!!

    @Test
    fun `the chart shows the last year and the change over a month`() = runTest {
        collectState()
        advanceUntilIdle()

        assertEquals(listOf(18_400, 18_600), state().weights.map { it.grams })
        assertEquals(18_600, state().latestWeightGrams)
        assertEquals(WeightChange(200, overMonth = true), state().weightChange)
    }

    @Test
    fun `saving the profile trims fields and keeps the month-only birth date`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.saveProfile(ProfileInput(" Арчи ", " бордер-колли ", LocalDate.of(2023, 3, 1), birthDayKnown = false))
        advanceUntilIdle()

        val dog = daos.dogs.value.single()
        assertEquals("Арчи", dog.name)
        assertEquals("бордер-колли", dog.breed)
        assertFalse(dog.birthDayKnown)
        assertEquals("old.jpg", dog.photoUri)
        assertTrue(deletedPhotos.isEmpty())
    }

    @Test
    fun `passport numbers are normalized and blank ones cleared`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.saveProfile(
            ProfileInput("Арчи", "", null, birthDayKnown = true, chipNumber = " 643 098 100 012 345 ", tattooNumber = " abc  1234 "),
        )
        advanceUntilIdle()
        var dog = daos.dogs.value.single()
        assertEquals("643098100012345", dog.chipNumber)
        assertEquals("ABC 1234", dog.tattooNumber)

        viewModel.saveProfile(ProfileInput("Арчи", "", null, birthDayKnown = true, chipNumber = "  ", tattooNumber = ""))
        advanceUntilIdle()
        dog = daos.dogs.value.single()
        assertNull(dog.chipNumber)
        assertNull(dog.tattooNumber)
    }

    @Test
    fun `a new photo replaces the old file`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.saveProfile(ProfileInput("Арчи", "", null, true, PhotoChange.Replace("content://picked")))
        advanceUntilIdle()

        assertEquals("new.jpg", daos.dogs.value.single().photoUri)
        assertEquals(listOf("old.jpg"), deletedPhotos)
    }

    @Test
    fun `intervals change and custom procedures get keywords from their name`() = runTest {
        collectState()
        advanceUntilIdle()

        viewModel.updateProcedure(state().procedures.single(), 14, name = "ignored for built-ins")
        viewModel.addProcedure("Чистка ушей", 30, CareCategory.VET)
        advanceUntilIdle()

        val (bath, ears) = daos.types.value
        assertEquals(14, bath.intervalDays)
        assertEquals(null, bath.name)
        assertEquals("Чистка ушей", ears.name)
        assertEquals(listOf("чистка", "ушей"), ears.keywords)
        assertEquals(CareCategory.VET, ears.category)
        assertEquals(CareCategory.CARE, bath.category)

        viewModel.updateProcedure(ears, 45, name = "Уши")
        advanceUntilIdle()
        assertEquals(listOf("уши"), daos.types.value.last().keywords)
    }

    @Test
    fun `a photo that can't be opened keeps the old one and still saves the profile`() = runTest {
        photoFails = true
        collectState()
        advanceUntilIdle()

        viewModel.saveProfile(ProfileInput("Бим", "", null, true, PhotoChange.Replace("content://broken")))
        advanceUntilIdle()

        val dog = daos.dogs.value.single()
        assertEquals("Бим", dog.name)
        assertEquals("old.jpg", dog.photoUri)
        assertEquals(DogNotice.PHOTO_FAILED, viewModel.notice.value)
    }

    @Test
    fun `backup results are reported once`() = runTest {
        viewModel.exportBackup("content://out")
        advanceUntilIdle()
        assertEquals(DogNotice.EXPORTED, viewModel.notice.value)
        viewModel.noticeShown()
        assertEquals(null, viewModel.notice.value)

        backupError = BackupFormatException(newerVersion = true)
        viewModel.importBackup("content://in")
        advanceUntilIdle()
        assertEquals(DogNotice.NEWER_VERSION, viewModel.notice.value)

        backupError = IOException("gone")
        viewModel.importBackup("content://in")
        advanceUntilIdle()
        assertEquals(DogNotice.FAILED, viewModel.notice.value)

        backupError = IllegalArgumentException("mode wt not supported")
        viewModel.exportBackup("content://out")
        advanceUntilIdle()
        assertEquals(DogNotice.FAILED, viewModel.notice.value)
    }
}
