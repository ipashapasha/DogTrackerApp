package com.example.dogtracker.data.repo

import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.domain.widget.TwoWeeks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** The 2×2 widget's procedure and the day it's counted from. */
data class NextEventOn(val event: NextEvent, val today: LocalDate)

/**
 * What the home screen widgets show, from the app's own database. The widgets observe these while
 * their session runs, so a record made meanwhile shows without waiting for a new session.
 */
class WidgetRepository(
    private val scheduleRepository: ScheduleRepository,
    private val currentDate: Flow<LocalDate>,
) {
    fun observeNextEvent(): Flow<NextEventOn> =
        combine(scheduleRepository.observeDueItems(), currentDate) { items, today -> NextEventOn(NextEvent.from(items, today), today) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTwoWeeks(): Flow<TwoWeeks> = currentDate.flatMapLatest { today ->
        scheduleRepository.observeDayMarks(TwoWeeks.period(today), today).map { marks -> TwoWeeks.build(today, marks) }
    }
}
