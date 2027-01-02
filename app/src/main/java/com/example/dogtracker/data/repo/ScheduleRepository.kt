package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.PlanDao
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.ProcedureTypeDao
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.DayMarks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ScheduleRepository(
    private val dogRepository: DogRepository,
    private val procedureTypeDao: ProcedureTypeDao,
    private val eventDao: EventDao,
    private val planDao: PlanDao,
    /**
     * Where the schedule is computed once for all its observers (Today, the calendar, the widgets,
     * reminders) instead of once each; null computes it per observer, as tests do.
     */
    shareScope: CoroutineScope? = null,
    private val zone: () -> ZoneId,
) {
    /** The due items and the open plans they came from. */
    private class Schedule(val dueItems: List<DueItem>, val openPlans: List<Plan>)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val freshSchedule: Flow<Schedule> = dogRepository.observeDogId()
        .flatMapLatest { dogId ->
            combine(
                procedureTypeDao.observeAll(dogId),
                eventDao.observeLastProcedureEvents(dogId),
                planDao.observeOpen(dogId),
            ) { types, lastEvents, plans ->
                Schedule(DueCalculator.calculate(types, lastEvents, plans, zone()), plans)
            }
        }

    // Stops a while after the last observer leaves and forgets the value, so a later one never starts from stale data.
    private val schedule: Flow<Schedule> = shareScope
        ?.let { freshSchedule.shareIn(it, SharingStarted.WhileSubscribed(SHARE_TIMEOUT_MILLIS, replayExpirationMillis = 0), replay = 1) }
        ?: freshSchedule

    /** Every procedure type with its next due date, soonest first, never-done ones last. */
    fun observeDueItems(): Flow<List<DueItem>> = schedule.map { it.dueItems }

    /**
     * Read from the database, not the shared schedule: right after a write the shared value can
     * still be the one from before it (Room re-emits a moment later), and callers ask exactly then.
     */
    suspend fun currentDueItems(): List<DueItem> = freshSchedule.first().dueItems

    /** Calendar marks for the days of [period] (see [DayMarks.build]). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDayMarks(period: CalendarPeriod, today: LocalDate): Flow<Map<LocalDate, List<DayMark>>> =
        dogRepository.observeDogId().flatMapLatest { dogId ->
            val zone = zone()
            combine(
                eventDao.observeBetween(
                    dogId,
                    period.start.atStartOfDay(zone).toInstant(),
                    period.end.plusDays(1).atStartOfDay(zone).toInstant(),
                ),
                schedule,
            ) { events, schedule ->
                // Every procedure type has a due item, so the types come with them.
                val types = schedule.dueItems.map { it.procedureType }
                DayMarks.build(period, today, events, types, schedule.dueItems, schedule.openPlans, zone)
            }
        }

    /** Remembers that these procedures were reminded about, so the daily check doesn't repeat itself. */
    suspend fun markReminded(procedureTypeIds: List<Long>, at: Instant) =
        procedureTypeDao.setLastReminderAt(procedureTypeIds, at)

    suspend fun updateProcedure(type: ProcedureType) = procedureTypeDao.update(type)

    /** A procedure the user names; the words of its name become voice keywords. */
    suspend fun addCustomProcedure(
        name: String,
        intervalDays: Int,
        category: CareCategory = CareCategory.CARE,
        emoji: String? = null,
    ): Long {
        val trimmed = name.trim()
        return procedureTypeDao.insert(
            ProcedureType(
                dogId = dogRepository.currentDogId(),
                name = trimmed,
                intervalDays = intervalDays,
                keywords = keywordsFor(trimmed),
                category = category,
                emoji = emoji,
            )
        )
    }

    suspend fun addPlan(procedureTypeId: Long, dueDate: LocalDate): Long =
        planDao.insert(
            Plan(
                dogId = dogRepository.currentDogId(),
                procedureTypeId = procedureTypeId,
                dueDate = dueDate,
            )
        )

    companion object {
        private const val MIN_KEYWORD_LENGTH = 3
        private const val SHARE_TIMEOUT_MILLIS = 5_000L

        /** "Чистка ушей" → ["чистка", "ушей"]; short words like "от" would match too much. */
        fun keywordsFor(name: String): List<String> =
            name.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.length >= MIN_KEYWORD_LENGTH }
    }
}
