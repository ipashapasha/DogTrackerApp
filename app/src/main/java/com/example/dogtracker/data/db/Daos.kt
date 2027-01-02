package com.example.dogtracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface DogDao {
    @Query("SELECT * FROM dogs ORDER BY id LIMIT 1")
    fun observeFirst(): Flow<Dog?>

    @Query("SELECT id FROM dogs ORDER BY id LIMIT 1")
    suspend fun firstId(): Long?

    @Insert
    suspend fun insert(dog: Dog): Long

    @Update
    suspend fun update(dog: Dog)
}

@Dao
interface ProcedureTypeDao {
    @Query("SELECT * FROM procedure_types WHERE dogId = :dogId ORDER BY id")
    fun observeAll(dogId: Long): Flow<List<ProcedureType>>

    @Insert
    suspend fun insert(type: ProcedureType): Long

    @Update
    suspend fun update(type: ProcedureType)

    @Query("UPDATE procedure_types SET lastReminderAt = :at WHERE id IN (:ids)")
    suspend fun setLastReminderAt(ids: List<Long>, at: Instant)
}

/** Latest recorded event per procedure type. */
data class LastProcedureEvent(
    val procedureTypeId: Long,
    val lastAt: Instant,
)

@Dao
interface EventDao {
    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun get(id: Long): Event?

    @Query(
        """
        SELECT procedureTypeId, MAX(at) AS lastAt FROM events
        WHERE dogId = :dogId AND kind = 'PROCEDURE' AND procedureTypeId IS NOT NULL
        GROUP BY procedureTypeId
        """
    )
    fun observeLastProcedureEvents(dogId: Long): Flow<List<LastProcedureEvent>>

    @Query(
        """
        SELECT * FROM events WHERE dogId = :dogId AND kind = 'WEIGHT'
        ORDER BY at DESC, id DESC LIMIT 1
        """
    )
    fun observeLatestWeight(dogId: Long): Flow<Event?>

    @Query("SELECT * FROM events WHERE dogId = :dogId AND kind = 'WEIGHT' AND weightGrams IS NOT NULL ORDER BY at, id")
    fun observeWeights(dogId: Long): Flow<List<Event>>

    /** Records from [from] (inclusive) to [until] (exclusive), for the calendar. */
    @Query("SELECT * FROM events WHERE dogId = :dogId AND at >= :from AND at < :until ORDER BY at, id")
    fun observeBetween(dogId: Long, from: Instant, until: Instant): Flow<List<Event>>

    @Query("SELECT * FROM events WHERE dogId = :dogId ORDER BY at DESC, id DESC")
    fun observeAll(dogId: Long): Flow<List<Event>>

    @Update
    suspend fun update(event: Event)

    @Query("SELECT id FROM plans WHERE doneEventId = :eventId")
    suspend fun plansClosedBy(eventId: Long): List<Long>

    @Query("UPDATE plans SET doneEventId = :eventId WHERE id IN (:planIds)")
    suspend fun reclosePlans(planIds: List<Long>, eventId: Long)

    /** Deletes the event and returns the plans it had closed (they reopen), so an undo can close them again. */
    @Transaction
    suspend fun deleteReturningClosedPlans(id: Long): List<Long> {
        val plans = plansClosedBy(id)
        delete(id)
        return plans
    }

    /** Puts a deleted event back under its old id and closes the plans it had closed. */
    @Transaction
    suspend fun restore(event: Event, closedPlanIds: List<Long>) {
        insert(event)
        if (closedPlanIds.isNotEmpty()) reclosePlans(closedPlanIds, event.id)
    }

    @Query("SELECT DISTINCT drug FROM events WHERE dogId = :dogId AND drug IS NOT NULL")
    suspend fun distinctDrugs(dogId: Long): List<String>

    @Insert
    suspend fun insert(event: Event): Long

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        """
        UPDATE plans SET doneEventId = :eventId
        WHERE procedureTypeId = :procedureTypeId AND doneEventId IS NULL
        """
    )
    suspend fun closeOpenPlans(procedureTypeId: Long, eventId: Long)

    /** Inserts the event and closes open plans of the same procedure type. */
    @Transaction
    suspend fun insertClosingPlans(event: Event): Long {
        val id = insert(event)
        if (event.kind == EventKind.PROCEDURE && event.procedureTypeId != null) {
            closeOpenPlans(event.procedureTypeId, id)
        }
        return id
    }

    @Insert
    suspend fun insertPlan(plan: Plan): Long

    @Update
    suspend fun updateDog(dog: Dog)

    /**
     * A passport import, all or nothing: the profile (null when no field of it was taken) and
     * past treatments. Plain inserts: an old vaccination must not close a plan for the next one.
     */
    @Transaction
    suspend fun importPassport(dog: Dog?, events: List<Event>): List<Long> {
        dog?.let { updateDog(it) }
        return events.map { insert(it) }
    }

    /** Takes a passport import back: removes its records and restores the profile as it was. */
    @Transaction
    suspend fun undoPassportImport(previousDog: Dog?, eventIds: List<Long>) {
        eventIds.forEach { delete(it) }
        previousDog?.let { updateDog(it) }
    }

    @Query("DELETE FROM plans WHERE id = :id")
    suspend fun deletePlan(id: Long)

    /**
     * Saves a voice or text phrase in one go. Events first, so a plan of the same type
     * said in the same phrase stays open. Returns (event ids, plan ids).
     */
    @Transaction
    suspend fun insertRecords(events: List<Event>, plans: List<Plan>): Pair<List<Long>, List<Long>> =
        events.map { insertClosingPlans(it) } to plans.map { insertPlan(it) }

    @Transaction
    suspend fun deleteRecords(eventIds: List<Long>, planIds: List<Long>) {
        eventIds.forEach { delete(it) }
        planIds.forEach { deletePlan(it) }
    }
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plans WHERE dogId = :dogId AND doneEventId IS NULL ORDER BY dueDate")
    fun observeOpen(dogId: Long): Flow<List<Plan>>

    @Insert
    suspend fun insert(plan: Plan): Long
}

/** Whole-database reads and the replace used by backup restore. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM dogs ORDER BY id")
    suspend fun dogs(): List<Dog>

    @Query("SELECT * FROM procedure_types ORDER BY id")
    suspend fun procedureTypes(): List<ProcedureType>

    @Query("SELECT * FROM events ORDER BY id")
    suspend fun events(): List<Event>

    @Query("SELECT * FROM plans ORDER BY id")
    suspend fun plans(): List<Plan>

    @Query("DELETE FROM plans")
    suspend fun deletePlans()

    @Query("DELETE FROM events")
    suspend fun deleteEvents()

    @Query("DELETE FROM procedure_types")
    suspend fun deleteProcedureTypes()

    @Query("DELETE FROM dogs")
    suspend fun deleteDogs()

    @Insert
    suspend fun insertDogs(dogs: List<Dog>)

    @Insert
    suspend fun insertProcedureTypes(types: List<ProcedureType>)

    @Insert
    suspend fun insertEvents(events: List<Event>)

    @Insert
    suspend fun insertPlans(plans: List<Plan>)

    /** All or nothing: a broken file leaves the current data untouched. Children first, parents last. */
    @Transaction
    suspend fun replaceAll(dogs: List<Dog>, types: List<ProcedureType>, events: List<Event>, plans: List<Plan>) {
        deletePlans()
        deleteEvents()
        deleteProcedureTypes()
        deleteDogs()
        insertDogs(dogs)
        insertProcedureTypes(types)
        insertEvents(events)
        insertPlans(plans)
    }
}
