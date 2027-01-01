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
)

/** Procedures that ship with the app. Display names come from string resources by key. */
enum class BuiltInProcedure(val defaultIntervalDays: Int) {
    FLEA_TICK(30),
    DEWORM(90),
    VACCINE(365),
    NAILS(28),
    BATH(21),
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
)

enum class EventKind { PROCEDURE, WEIGHT, NOTE }

enum class EventSource { VOICE, TAP, TEXT }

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
