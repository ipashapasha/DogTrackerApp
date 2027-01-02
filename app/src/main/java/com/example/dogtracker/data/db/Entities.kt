package com.example.dogtracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

// The MVP has a single dog, but every table keeps dogId so multi-dog support
// doesn't need a migration later.

@Entity(tableName = "dogs")
data class Dog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Empty until the user fills in the profile (voice onboarding). */
    val name: String = "",
    val breed: String? = null,
    val birthDate: LocalDate? = null,
    val photoUri: String? = null,
    /** False when only the month and year of birth are known; [birthDate] is then the 1st of that month. */
    @ColumnInfo(defaultValue = "1")
    val birthDayKnown: Boolean = true,
    /** Microchip number from the passport, without spaces (see PetIdentifiers). */
    val chipNumber: String? = null,
    /** Tattoo (brand) number from the passport. */
    val tattooNumber: String? = null,
)

/** What kind of care a record is; it picks the color of its mark in the Today calendar. */
enum class CareCategory {
    /** Medications: flea and tick, deworming. */
    MEDS,

    /** Grooming and the like: nails, bath, and by default the user's own procedures. */
    CARE,

    /** Vet visits: vaccinations. */
    VET,

    /** Weight records; not a procedure category. */
    WEIGHT;

    /** Medications and vaccinations are recorded with a drug; grooming gets an optional note instead. */
    val takesDrug: Boolean
        get() = this == MEDS || this == VET

    /** A custom procedure's emoji until the user picks one; weight's marks the calendar. */
    val emoji: String
        get() = when (this) {
            MEDS -> "💊"
            CARE -> "🐾"
            VET -> "🩺"
            WEIGHT -> "⚖️"
        }
}

/** Procedures that ship with the app. Display names come from string resources by key; the emoji is fixed. */
enum class BuiltInProcedure(val defaultIntervalDays: Int, val category: CareCategory, val emoji: String) {
    FLEA_TICK(30, CareCategory.MEDS, "🦟"),
    DEWORM(90, CareCategory.MEDS, "🪱"),
    VACCINE(365, CareCategory.VET, "💉"),
    NAILS(28, CareCategory.CARE, "✂️"),
    BATH(21, CareCategory.CARE, "🛁"),
}

@Entity(
    tableName = "procedure_types",
    foreignKeys = [
        ForeignKey(Dog::class, ["id"], ["dogId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("dogId")],
)
data class ProcedureType(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dogId: Long,
    /** Set for built-in procedures; null for ones the user created. */
    val builtIn: BuiltInProcedure? = null,
    /** User-entered name; null for built-ins, which are named via string resources. */
    val name: String? = null,
    val intervalDays: Int,
    /** Extra words the voice parser should recognize for this procedure. */
    val keywords: List<String> = emptyList(),
    val lastReminderAt: Instant? = null,
    @ColumnInfo(defaultValue = "CARE")
    val category: CareCategory = builtIn?.category ?: CareCategory.CARE,
    /** The emoji the user picked for a custom procedure; null follows [category]. Built-ins ignore it. */
    val emoji: String? = null,
)

/** The emoji shown for the procedure in lists and on the calendar. */
val ProcedureType.displayEmoji: String
    get() = builtIn?.emoji ?: emoji ?: category.emoji

enum class EventKind { PROCEDURE, WEIGHT, NOTE }

enum class EventSource {
    VOICE,
    TAP,
    TEXT,

    /** Read from the paper pet passport (passport scan). */
    SCAN,
}

@Entity(
    tableName = "events",
    foreignKeys = [
        ForeignKey(Dog::class, ["id"], ["dogId"], onDelete = ForeignKey.CASCADE),
        // No cascade: deleting a procedure type must not silently wipe its history.
        ForeignKey(ProcedureType::class, ["id"], ["procedureTypeId"]),
    ],
    indices = [
        Index("dogId"),
        Index("procedureTypeId"),
        Index("dogId", "kind", "at"),
    ],
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dogId: Long,
    val kind: EventKind,
    /** Only set when [kind] is [EventKind.PROCEDURE]. */
    val procedureTypeId: Long? = null,
    /** When it happened, as the user said it (not when it was recorded). */
    val at: Instant,
    /** Grams avoid rounding errors; shown in kg. */
    val weightGrams: Int? = null,
    /** Value as spoken, e.g. "41 lb". */
    val rawValue: String? = null,
    val drug: String? = null,
    val note: String? = null,
    val source: EventSource,
    val createdAt: Instant,
    val editedAt: Instant? = null,
)

/** A procedure planned for a future date. Closed once an event of the same type is recorded. */
@Entity(
    tableName = "plans",
    foreignKeys = [
        ForeignKey(Dog::class, ["id"], ["dogId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ProcedureType::class, ["id"], ["procedureTypeId"], onDelete = ForeignKey.CASCADE),
        // Deleting the closing event (e.g. undo) reopens the plan.
        ForeignKey(Event::class, ["id"], ["doneEventId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("dogId"), Index("procedureTypeId"), Index("doneEventId")],
)
data class Plan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dogId: Long,
    val procedureTypeId: Long,
    val dueDate: LocalDate,
    val doneEventId: Long? = null,
)
