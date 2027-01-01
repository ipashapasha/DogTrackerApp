package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.PlanDao
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.ProcedureTypeDao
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

    /** Remembers that these procedures were reminded about, so the daily check doesn't repeat itself. */
    suspend fun markReminded(procedureTypeIds: List<Long>, at: Instant) =
        procedureTypeDao.setLastReminderAt(procedureTypeIds, at)

    suspend fun updateProcedure(type: ProcedureType) = procedureTypeDao.update(type)

    /** A procedure the user names; the words of its name become voice keywords. */
    suspend fun addCustomProcedure(name: String, intervalDays: Int): Long {
        val trimmed = name.trim()
        return procedureTypeDao.insert(
            ProcedureType(
                dogId = dogRepository.currentDogId(),
                name = trimmed,
                intervalDays = intervalDays,
                keywords = keywordsFor(trimmed),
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
