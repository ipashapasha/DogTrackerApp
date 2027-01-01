package com.example.dogtracker.ui.today

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

data class TodayUiState(
    val today: LocalDate,
    /** Null until the dog profile has a name; the header then shows only the date. */
    val dog: DogHeader?,
    val sections: DueSections,
    val undo: DoneMessage? = null,
    /** Show the POST_NOTIFICATIONS request now (set after the first mark). */
    val requestNotificationPermission: Boolean = false,
    /** Whether the request already happened; the "reminders are off" banner only shows after it. */
    val notificationPermissionAsked: Boolean = false,
)

data class DogHeader(
    val name: String,
    val breed: String?,
    /** Whole years, or null when the dog is under a year old (see [ageMonths]) or the birth date is unknown. */
    val ageYears: Int?,
    val ageMonths: Int?,
    val weightGrams: Int?,
    val photo: String? = null,
) {
    companion object {
        fun from(dog: Dog, latestWeight: Event?, today: LocalDate): DogHeader? {
            if (dog.name.isBlank()) return null
            val age = dog.birthDate?.takeIf { !it.isAfter(today) }?.let { Period.between(it, today) }
            return DogHeader(
                name = dog.name,
                breed = dog.breed?.takeIf { it.isNotBlank() },
                ageYears = age?.years?.takeIf { it >= 1 },
                ageMonths = age?.takeIf { it.years < 1 }?.months,
                weightGrams = latestWeight?.weightGrams,
                photo = dog.photoUri,
            )
        }
    }
}

data class DueEntry(
    val item: DueItem,
    /** Days from today to the due date: negative when overdue, null when never done. */
    val daysUntil: Long?,
)

data class DueSections(
    val overdue: List<DueEntry> = emptyList(),
    val thisWeek: List<DueEntry> = emptyList(),
    val later: List<DueEntry> = emptyList(),
    val neverDone: List<DueEntry> = emptyList(),
) {
    val isEmpty get() = overdue.isEmpty() && thisWeek.isEmpty() && later.isEmpty() && neverDone.isEmpty()

    val all: List<DueEntry> get() = overdue + thisWeek + later + neverDone

    companion object {
        /** "This week" is the next 7 days (today included), not the calendar week. */
        const val THIS_WEEK_DAYS = 7

        fun from(items: List<DueItem>, today: LocalDate): DueSections {
            val entries = items.map { item ->
                DueEntry(item, item.dueDate?.let { ChronoUnit.DAYS.between(today, it) })
            }
            return DueSections(
                overdue = entries.filter { it.daysUntil != null && it.daysUntil < 0 },
                thisWeek = entries.filter { it.daysUntil != null && it.daysUntil in 0 until THIS_WEEK_DAYS },
                later = entries.filter { it.daysUntil != null && it.daysUntil >= THIS_WEEK_DAYS },
                neverDone = entries.filter { it.daysUntil == null },
            )
        }
    }
}

/** Shown in the undo snackbar after a procedure is marked done by tap. */
data class DoneMessage(
    val eventId: Long,
    val procedureType: ProcedureType,
    /** When it's due next, so the user sees the date in the list is the next time, not today. */
    val nextDueDate: LocalDate,
)
