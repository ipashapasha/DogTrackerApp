package com.example.dogtracker.reminders

import com.example.dogtracker.data.repo.DueItem
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The daily check runs around this local time (Doze may push it later). */
val REMINDER_TIME: LocalTime = LocalTime.of(10, 0)

/** Time until the next [at] strictly after [now], in [now]'s zone. DST gaps and overlaps are handled by java.time. */
fun delayUntilNextRun(now: ZonedDateTime, at: LocalTime = REMINDER_TIME): Duration {
    val todayRun = ZonedDateTime.of(now.toLocalDate(), at, now.zone)
    val next = if (todayRun.isAfter(now)) todayRun else ZonedDateTime.of(now.toLocalDate().plusDays(1), at, now.zone)
    return Duration.between(now, next)
}

object ReminderSelector {
    /**
     * Procedures to remind about [today]: due today or overdue, at most once per day.
     * Overdue ones repeat daily until done. Never-done procedures have no due date and are skipped.
     */
    fun select(
        items: List<DueItem>,
        today: LocalDate,
        zone: ZoneId,
        ignoreAlreadyReminded: Boolean = false,
    ): List<DueItem> = items.filter { item ->
        val due = item.dueDate ?: return@filter false
        if (due.isAfter(today)) return@filter false
        val remindedOn = item.procedureType.lastReminderAt?.atZone(zone)?.toLocalDate()
        ignoreAlreadyReminded || remindedOn == null || remindedOn.isBefore(today)
    }
}
