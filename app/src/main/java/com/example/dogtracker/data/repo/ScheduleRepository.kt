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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ScheduleRepository(
    private val dogRepository: DogRepository,
    private val procedureTypeDao: ProcedureTypeDao,
    private val eventDao: EventDao,
    private val planDao: PlanDao,
    private val zone: () -> ZoneId,
) {
    /** Every procedure type with its next due date, soonest first, never-done ones last. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDueItems(): Flow<List<DueItem>> =
        dogRepository.observeDogId().flatMapLatest { dogId ->
            combine(
                procedureTypeDao.observeAll(dogId),
                eventDao.observeLastProcedureEvents(dogId),
                planDao.observeOpen(dogId),
            ) { types, lastEvents, plans ->
                DueCalculator.calculate(types, lastEvents, plans, zone())
            }
        }

    suspend fun currentDueItems(): List<DueItem> = observeDueItems().first()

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
                procedureTypeDao.observeAll(dogId),
                observeDueItems(),
                planDao.observeOpen(dogId),
            ) { events, types, dueItems, plans ->
                DayMarks.build(period, today, events, types, dueItems, plans, zone)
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

        /** "Чистка ушей" → ["чистка", "ушей"]; short words like "от" would match too much. */
        fun keywordsFor(name: String): List<String> =
            name.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.length >= MIN_KEYWORD_LENGTH }
    }
}
