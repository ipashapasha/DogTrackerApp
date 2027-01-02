package com.example.dogtracker.data.backup

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

/**
 * The JSON backup. Times are epoch milliseconds, dates ISO strings, enums by name, so the file
 * stays readable and doesn't depend on Room's storage format. Bump [CURRENT_VERSION] on any
 * incompatible change and keep reading older versions.
 */
@Serializable
data class BackupFile(
    // Required in the file: without them some other app's JSON with similar keys would pass as a backup.
    @Required val format: String = FORMAT,
    @Required val version: Int = CURRENT_VERSION,
    val exportedAt: Long,
    val dogs: List<DogDto>,
    val procedureTypes: List<ProcedureTypeDto>,
    val events: List<EventDto>,
    val plans: List<PlanDto>,
    /** The dog's photo as a Base64 JPEG (already downscaled by the app), or null. */
    val photoJpeg: String? = null,
) {
    companion object {
        const val FORMAT = "telltail-backup"

        /** Files saved before the app was renamed to TellTail. */
        val LEGACY_FORMATS = setOf("dogtracker-backup")
        const val CURRENT_VERSION = 1
    }
}

@Serializable
data class DogDto(
    val id: Long,
    val name: String,
    val breed: String? = null,
    val birthDate: String? = null,
    val birthDayKnown: Boolean = true,
    /** Added after version 1 files were first written; missing means none. */
    val chipNumber: String? = null,
    val tattooNumber: String? = null,
)

@Serializable
data class ProcedureTypeDto(
    val id: Long,
    val dogId: Long,
    val builtIn: String? = null,
    val name: String? = null,
    val intervalDays: Int,
    val keywords: List<String> = emptyList(),
    /** Added after version 1 files were first written; missing means the built-in's own or CARE. */
    val category: String? = null,
    /** Added later too; missing means the procedure follows its category's emoji. */
    val emoji: String? = null,
)

@Serializable
data class EventDto(
    val id: Long,
    val dogId: Long,
    val kind: String,
    val procedureTypeId: Long? = null,
    val at: Long,
    val weightGrams: Int? = null,
    val rawValue: String? = null,
    val drug: String? = null,
    val note: String? = null,
    val source: String,
    val createdAt: Long,
    val editedAt: Long? = null,
)

@Serializable
data class PlanDto(
    val id: Long,
    val dogId: Long,
    val procedureTypeId: Long,
    val dueDate: String,
    val doneEventId: Long? = null,
)

/** The file isn't a TellTail backup, or it's from a newer app version. */
class BackupFormatException(val newerVersion: Boolean, cause: Throwable? = null) : Exception(cause)

object BackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException(newerVersion = false, cause = e)
        }
        if (file.format != BackupFile.FORMAT && file.format !in BackupFile.LEGACY_FORMATS) {
            throw BackupFormatException(newerVersion = false)
        }
        if (file.version > BackupFile.CURRENT_VERSION) throw BackupFormatException(newerVersion = true)
        return file
    }

    // The photo travels separately (photoJpeg), so the file name isn't kept.
    fun Dog.toDto() = DogDto(id, name, breed, birthDate?.toString(), birthDayKnown, chipNumber, tattooNumber)
    fun DogDto.toEntity(photo: String?) =
        Dog(id, name, breed, birthDate?.let(LocalDate::parse), photo, birthDayKnown, chipNumber, tattooNumber)

    // lastReminderAt isn't data the user made; after a restore the daily check starts fresh.
    fun ProcedureType.toDto() = ProcedureTypeDto(id, dogId, builtIn?.name, name, intervalDays, keywords, category.name, emoji)
    fun ProcedureTypeDto.toEntity(): ProcedureType {
        val builtIn = builtIn?.let(BuiltInProcedure::valueOf)
        return ProcedureType(
            id = id,
            dogId = dogId,
            builtIn = builtIn,
            name = name,
            intervalDays = intervalDays,
            keywords = keywords,
            category = category?.let(CareCategory::valueOf) ?: builtIn?.category ?: CareCategory.CARE,
            emoji = emoji,
        )
    }

    fun Event.toDto() = EventDto(
        id, dogId, kind.name, procedureTypeId, at.toEpochMilli(), weightGrams, rawValue, drug, note,
        source.name, createdAt.toEpochMilli(), editedAt?.toEpochMilli(),
    )
    fun EventDto.toEntity() = Event(
        id, dogId, EventKind.valueOf(kind), procedureTypeId, Instant.ofEpochMilli(at), weightGrams, rawValue, drug,
        note, EventSource.valueOf(source), Instant.ofEpochMilli(createdAt), editedAt?.let(Instant::ofEpochMilli),
    )

    fun Plan.toDto() = PlanDto(id, dogId, procedureTypeId, dueDate.toString(), doneEventId)
    fun PlanDto.toEntity() = Plan(id, dogId, procedureTypeId, LocalDate.parse(dueDate), doneEventId)
}
