package com.example.dogtracker.data.backup

import com.example.dogtracker.data.backup.BackupCodec.toDto
import com.example.dogtracker.data.backup.BackupCodec.toEntity
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class BackupCodecTest {
    private val dog = Dog(id = 1, name = "Арчи", breed = "бордер-колли", birthDate = LocalDate.of(2023, 3, 1), photoUri = "dog-1.jpg", birthDayKnown = false,
        chipNumber = "643098100012345", tattooNumber = "ABC 1234",
    )
    private val custom = ProcedureType(
        id = 7, dogId = 1, name = "Чистка ушей", intervalDays = 14, keywords = listOf("чистка", "ушей"), category = CareCategory.VET,
        emoji = "👂",
    )
    private val bath = ProcedureType(id = 5, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21, lastReminderAt = Instant.EPOCH)
    private val weight = Event(
        id = 3, dogId = 1, kind = EventKind.WEIGHT, at = Instant.parse("2026-12-31T20:00:00Z"), weightGrams = 18_597,
        rawValue = "41 lb", source = EventSource.VOICE, createdAt = Instant.parse("2027-01-01T09:00:00Z"),
        editedAt = Instant.parse("2027-01-01T10:00:00Z"),
    )
    private val plan = Plan(id = 2, dogId = 1, procedureTypeId = 5, dueDate = LocalDate.of(2027, 3, 14), doneEventId = null)

    private fun file() = BackupFile(
        exportedAt = 1L,
        dogs = listOf(dog.toDto()),
        procedureTypes = listOf(bath.toDto(), custom.toDto()),
        events = listOf(weight.toDto()),
        plans = listOf(plan.toDto()),
        photoJpeg = "AAEC",
    )

    @Test
    fun `everything survives a round trip through JSON`() {
        val decoded = BackupCodec.decode(BackupCodec.encode(file()))

        assertEquals(dog.copy(photoUri = "restored.jpg"), decoded.dogs.single().toEntity("restored.jpg"))
        // The reminder bookkeeping isn't user data and starts fresh.
        assertEquals(listOf(bath.copy(lastReminderAt = null), custom), decoded.procedureTypes.map { it.toEntity() })
        assertEquals(weight, decoded.events.single().toEntity())
        assertEquals(plan, decoded.plans.single().toEntity())
        assertEquals("AAEC", decoded.photoJpeg)
    }

    @Test
    fun `the file is readable JSON with a format marker and version`() {
        val text = BackupCodec.encode(file())
        assertTrue(text.contains("\"format\": \"telltail-backup\""))
        assertTrue(text.contains("\"version\": 1"))
        assertTrue(text.contains("\"dueDate\": \"2027-03-14\""))
        assertFalse(text.contains("lastReminderAt"))
    }

    @Test
    fun `files from before emoji leave procedures on their category's`() {
        val old = Regex(""",\s*"emoji": "[^"]+"""").replace(BackupCodec.encode(file()), "")
        assertEquals(listOf(null, null), BackupCodec.decode(old).procedureTypes.map { it.toEntity().emoji })
    }

    @Test
    fun `files from before categories get the built-in's category or care`() {
        val old = Regex(""",\s*"category": "[A-Z]+"""").replace(BackupCodec.encode(file()), "")
        val types = BackupCodec.decode(old).procedureTypes.map { it.toEntity() }
        assertEquals(listOf(CareCategory.CARE, CareCategory.CARE), types.map { it.category })
        assertEquals(CareCategory.MEDS, ProcedureTypeDto(1, 1, "DEWORM", null, 90).toEntity().category)
    }

    @Test
    fun `files from before the passport numbers have none`() {
        val old = Regex(""",\s*"(chipNumber|tattooNumber)": "[^"]*"""").replace(BackupCodec.encode(file()), "")
        val dog = BackupCodec.decode(old).dogs.single().toEntity(null)
        assertNull(dog.chipNumber)
        assertNull(dog.tattooNumber)
        assertEquals("Арчи", dog.name)
    }

    @Test
    fun `unknown fields from a later minor change are ignored`() {
        val text = BackupCodec.encode(file()).replaceFirst("{", "{\"somethingNew\": 42,")
        assertEquals(1, BackupCodec.decode(text).dogs.size)
    }

    @Test
    fun `other files and newer versions are rejected`() {
        fun rejected(text: String): BackupFormatException? = try {
            BackupCodec.decode(text)
            null
        } catch (e: BackupFormatException) {
            e
        }

        assertFalse(rejected("not json at all")!!.newerVersion)
        assertFalse(rejected("""{"hello": "world"}""")!!.newerVersion)
        assertFalse(rejected(BackupCodec.encode(file()).replace("telltail-backup", "something-else"))!!.newerVersion)
        // Copies saved before the rename still open.
        if (rejected(BackupCodec.encode(file()).replace("telltail-backup", "dogtracker-backup")) != null) fail("a legacy file was rejected")
        assertTrue(rejected(BackupCodec.encode(file().copy(version = 2)))!!.newerVersion)
        // Same keys but no marker: not ours.
        val unmarked = BackupCodec.encode(file()).lines().filterNot { "\"format\"" in it || "\"version\"" in it }.joinToString("\n")
        assertFalse(rejected(unmarked)!!.newerVersion)
        if (rejected(BackupCodec.encode(file())) != null) fail("a valid file was rejected")
    }
}
