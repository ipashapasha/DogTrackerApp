package com.example.dogtracker.data.repo

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Emits today's date and again right after each local midnight, so screens left open roll over. */
fun dateTicker(now: () -> Instant, zone: () -> ZoneId): Flow<LocalDate> = flow {
    while (true) {
        val current = now().atZone(zone())
        emit(current.toLocalDate())
        val nextMidnight = current.toLocalDate().plusDays(1).atStartOfDay(current.zone)
        // Re-checked at least hourly in case the clock or time zone changes.
        val untilMidnight = Duration.between(current, nextMidnight).toMillis()
        delay(untilMidnight.coerceIn(1_000, 60 * 60 * 1_000))
    }
}.distinctUntilChanged()
