package com.example.dogtracker.data.repo

import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.domain.widget.TwoWeeks
import com.example.dogtracker.data.db.EventDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the home screen widgets show, read from the app's own database when a widget updates. */
class WidgetRepository(
    private val scheduleRepository: ScheduleRepository,
    private val dogRepository: DogRepository,
    private val eventDao: EventDao,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    private fun today(): LocalDate = now().atZone(zone()).toLocalDate()

    /**
     * Emits when something the widgets show may have changed: any record added, edited or
     * deleted, a plan, a procedure's interval. Room re-emits on every write to these tables.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeChanges(): Flow<Unit> = combine(
        scheduleRepository.observeDueItems(),
        dogRepository.observeDogId().flatMapLatest { eventDao.observeAll(it) },
    ) { _, _ -> }

    suspend fun nextEvent(): NextEvent = NextEvent.from(scheduleRepository.currentDueItems(), today())

    suspend fun twoWeeks(): TwoWeeks {
        val today = today()
        return TwoWeeks.build(today, scheduleRepository.observeDayMarks(TwoWeeks.period(today), today).first())
    }
}
