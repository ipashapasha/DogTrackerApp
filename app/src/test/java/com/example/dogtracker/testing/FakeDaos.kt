package com.example.dogtracker.testing

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.DogDao
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.LastProcedureEvent
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.PlanDao
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.ProcedureTypeDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Instant

/** In-memory stand-ins for the Room DAOs, mirroring the FK behavior the repositories rely on. */
class FakeDaos {
    val dogs = MutableStateFlow(listOf(Dog(id = 1)))
    val types = MutableStateFlow<List<ProcedureType>>(emptyList())
    val events = MutableStateFlow<List<Event>>(emptyList())
    val plans = MutableStateFlow<List<Plan>>(emptyList())

    private var nextId = 1_000L

    val dogDao = object : DogDao {
        override fun observeFirst(): Flow<Dog?> = dogs.map { list -> list.minByOrNull { it.id } }
        override suspend fun firstId(): Long? = dogs.value.minOfOrNull { it.id }
        override suspend fun insert(dog: Dog): Long = (nextId++).also { id -> dogs.update { it + dog.copy(id = id) } }
        override suspend fun update(dog: Dog) = dogs.update { list -> list.map { if (it.id == dog.id) dog else it } }
    }

    val procedureTypeDao = object : ProcedureTypeDao {
        override fun observeAll(dogId: Long): Flow<List<ProcedureType>> =
            types.map { list -> list.filter { it.dogId == dogId }.sortedBy { it.id } }
        override suspend fun insert(type: ProcedureType): Long =
            (nextId++).also { id -> types.update { it + type.copy(id = id) } }
        override suspend fun update(type: ProcedureType) =
            types.update { list -> list.map { if (it.id == type.id) type else it } }
        override suspend fun setLastReminderAt(ids: List<Long>, at: Instant) =
            types.update { list -> list.map { if (it.id in ids) it.copy(lastReminderAt = at) else it } }
    }

    val eventDao = object : EventDao {
        override suspend fun get(id: Long): Event? = events.value.find { it.id == id }

        override fun observeLastProcedureEvents(dogId: Long): Flow<List<LastProcedureEvent>> = events.map { list ->
            list.filter { it.dogId == dogId && it.kind == EventKind.PROCEDURE && it.procedureTypeId != null }
                .groupBy { it.procedureTypeId!! }
                .map { (typeId, typeEvents) -> LastProcedureEvent(typeId, typeEvents.maxOf { it.at }) }
        }

        override fun observeLatestWeight(dogId: Long): Flow<Event?> = events.map { list ->
            list.filter { it.dogId == dogId && it.kind == EventKind.WEIGHT }
                .maxWithOrNull(compareBy<Event> { it.at }.thenBy { it.id })
        }

        override fun observeWeights(dogId: Long): Flow<List<Event>> = events.map { list ->
            list.filter { it.dogId == dogId && it.kind == EventKind.WEIGHT && it.weightGrams != null }
                .sortedWith(compareBy<Event> { it.at }.thenBy { it.id })
        }

        override fun observeBetween(dogId: Long, from: Instant, until: Instant): Flow<List<Event>> = events.map { list ->
            list.filter { it.dogId == dogId && it.at >= from && it.at < until }.sortedWith(compareBy<Event> { it.at }.thenBy { it.id })
        }

        override fun observeAll(dogId: Long): Flow<List<Event>> = events.map { list ->
            list.filter { it.dogId == dogId }.sortedWith(compareByDescending<Event> { it.at }.thenByDescending { it.id })
        }

        override suspend fun update(event: Event) =
            events.update { list -> list.map { if (it.id == event.id) event else it } }

        override suspend fun updateDog(dog: Dog) = dogDao.update(dog)

        override suspend fun plansClosedBy(eventId: Long): List<Long> =
            plans.value.filter { it.doneEventId == eventId }.map { it.id }

        override suspend fun reclosePlans(planIds: List<Long>, eventId: Long) =
            plans.update { list -> list.map { if (it.id in planIds) it.copy(doneEventId = eventId) else it } }

        override suspend fun distinctDrugs(dogId: Long): List<String> =
            events.value.filter { it.dogId == dogId }.mapNotNull { it.drug }.distinct()

        // Like Room: a non-zero id is kept (used to restore a deleted event).
        override suspend fun insert(event: Event): Long =
            (if (event.id != 0L) event.id else nextId++).also { id -> events.update { it + event.copy(id = id) } }

        override suspend fun delete(id: Long) {
            events.update { list -> list.filterNot { it.id == id } }
            // FK ON DELETE SET NULL reopens plans closed by this event.
            plans.update { list -> list.map { if (it.doneEventId == id) it.copy(doneEventId = null) else it } }
        }

        override suspend fun insertPlan(plan: Plan): Long =
            (nextId++).also { id -> plans.update { it + plan.copy(id = id) } }

        override suspend fun deletePlan(id: Long) = plans.update { list -> list.filterNot { it.id == id } }

        override suspend fun closeOpenPlans(procedureTypeId: Long, eventId: Long) = plans.update { list ->
            list.map {
                if (it.procedureTypeId == procedureTypeId && it.doneEventId == null) it.copy(doneEventId = eventId) else it
            }
        }
    }

    val planDao = object : PlanDao {
        override fun observeOpen(dogId: Long): Flow<List<Plan>> =
            plans.map { list -> list.filter { it.dogId == dogId && it.doneEventId == null }.sortedBy { it.dueDate } }
        override suspend fun insert(plan: Plan): Long =
            (nextId++).also { id -> plans.update { it + plan.copy(id = id) } }
    }
}
