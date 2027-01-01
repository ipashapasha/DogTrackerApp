package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.PlanDao
import com.example.dogtracker.data.db.ProcedureTypeDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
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

    suspend fun addPlan(procedureTypeId: Long, dueDate: LocalDate): Long =
        planDao.insert(
            Plan(
                dogId = dogRepository.currentDogId(),
                procedureTypeId = procedureTypeId,
                dueDate = dueDate,
            )
        )
}
