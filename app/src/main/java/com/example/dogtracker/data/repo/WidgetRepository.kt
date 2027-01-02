package com.example.dogtracker.data.repo

import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.domain.widget.TwoWeeks
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the home screen widgets show, read from the app's own database when a widget updates. */
class WidgetRepository(
    private val scheduleRepository: ScheduleRepository,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    private fun today(): LocalDate = now().atZone(zone()).toLocalDate()

    suspend fun nextEvent(): NextEvent = NextEvent.from(scheduleRepository.currentDueItems(), today())

    suspend fun twoWeeks(): TwoWeeks {
        val today = today()
        return TwoWeeks.build(today, scheduleRepository.observeDayMarks(TwoWeeks.period(today), today).first())
    }
}
