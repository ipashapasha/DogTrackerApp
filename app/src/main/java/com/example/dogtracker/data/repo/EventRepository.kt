package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.time.Instant

/** A deleted event and the plans it had closed, kept for undo. */
data class DeletedEvent(val event: Event, val closedPlanIds: List<Long>)

class EventRepository(
    private val dogRepository: DogRepository,
    private val eventDao: EventDao,
    private val now: () -> Instant,
) {
    /** Records a procedure as done and closes its open plan, if any. Returns the event id. */
    suspend fun markProcedureDone(
        procedureTypeId: Long,
        source: EventSource,
        at: Instant = now(),
    ): Long = eventDao.insertClosingPlans(
        Event(
            dogId = dogRepository.currentDogId(),
            kind = EventKind.PROCEDURE,
            procedureTypeId = procedureTypeId,
            at = at,
            source = source,
            createdAt = now(),
        )
    )

    /** Deleting the event that closed a plan reopens that plan. */
    suspend fun deleteEvent(id: Long) = eventDao.delete(id)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeEvents(): Flow<List<Event>> =
        dogRepository.observeDogId().flatMapLatest { eventDao.observeAll(it) }

    /** Deletes from the history; the result can be passed to [restore] for undo. */
    suspend fun deleteForUndo(event: Event): DeletedEvent =
        DeletedEvent(event, eventDao.deleteReturningClosedPlans(event.id))

    suspend fun restore(deleted: DeletedEvent) = eventDao.restore(deleted.event, deleted.closedPlanIds)

    /** Saves an edit from the history; [Event.editedAt] is set here. */
    suspend fun update(event: Event) = eventDao.update(event.copy(editedAt = now()))

    /** Weight records, oldest first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeWeights(): Flow<List<Event>> =
        dogRepository.observeDogId().flatMapLatest { eventDao.observeWeights(it) }

    /** Records a weight said or typed outside the voice sheet (onboarding). */
    suspend fun addWeight(grams: Int, source: EventSource, at: Instant = now()): Long = eventDao.insert(
        Event(
            dogId = dogRepository.currentDogId(),
            kind = EventKind.WEIGHT,
            at = at,
            weightGrams = grams,
            source = source,
            createdAt = now(),
        )
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeLatestWeight(): Flow<Event?> =
        dogRepository.observeDogId().flatMapLatest { eventDao.observeLatestWeight(it) }
}
