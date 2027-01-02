package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.Plan
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.ProcedureTypeDao
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.ProcedureRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What one save created, so it can be undone. */
data class SavedRecords(val eventIds: List<Long>, val planIds: List<Long>)

/** Turns parsed drafts into events and plans. */
class RecordRepository(
    private val dogRepository: DogRepository,
    private val procedureTypeDao: ProcedureTypeDao,
    private val eventDao: EventDao,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeProcedureTypes(): Flow<List<ProcedureType>> =
        dogRepository.observeDogId().flatMapLatest { procedureTypeDao.observeAll(it) }

    /**
     * A procedure dated after today is a plan, not a mark. Drafts that can't be saved
     * (a weight without a number, a procedure type that no longer exists) are skipped.
     */
    suspend fun save(drafts: List<Draft>, source: EventSource): SavedRecords {
        val dogId = dogRepository.currentDogId()
        val types = procedureTypeDao.observeAll(dogId).first()
        val zone = zone()
        val created = now()
        val today = created.atZone(zone).toLocalDate()
        val events = mutableListOf<Event>()
        val plans = mutableListOf<Plan>()

        drafts.forEach { draft ->
            val at = draft.at.atZone(zone).toInstant()
            when (draft.kind) {
                DraftKind.PROCEDURE -> {
                    val type = draft.procedure?.let { resolve(it, types) } ?: return@forEach
                    if (draft.at.toLocalDate().isAfter(today)) {
                        plans += Plan(dogId = dogId, procedureTypeId = type.id, dueDate = draft.at.toLocalDate())
                    } else {
                        events += Event(
                            dogId = dogId,
                            kind = EventKind.PROCEDURE,
                            procedureTypeId = type.id,
                            at = at,
                            drug = draft.drug.takeIf { type.category.takesDrug },
                            // A word after "помыли" is a remark, not a drug ("помыли новым шампунем").
                            note = if (type.category.takesDrug) draft.note else draft.note ?: draft.drug,
                            source = source,
                            createdAt = created,
                        )
                    }
                }
                DraftKind.WEIGHT -> {
                    val grams = draft.weightGrams ?: return@forEach
                    events += Event(
                        dogId = dogId,
                        kind = EventKind.WEIGHT,
                        at = at,
                        weightGrams = grams,
                        rawValue = draft.rawValue,
                        source = source,
                        createdAt = created,
                    )
                }
                DraftKind.NOTE -> events += Event(
                    dogId = dogId,
                    kind = EventKind.NOTE,
                    at = at,
                    note = draft.note,
                    source = source,
                    createdAt = created,
                )
                // Profile phrases are applied by the voice onboarding (step 9), not saved as records.
                DraftKind.PROFILE -> Unit
            }
        }
        val (eventIds, planIds) = eventDao.insertRecords(events, plans)
        return SavedRecords(eventIds, planIds)
    }

    /** Deleting an event reopens the plans it closed (FK SET NULL). */
    suspend fun undo(saved: SavedRecords) = eventDao.deleteRecords(saved.eventIds, saved.planIds)

    companion object {
        fun resolve(ref: ProcedureRef, types: List<ProcedureType>): ProcedureType? = when (ref) {
            is ProcedureRef.BuiltIn -> BuiltInProcedure.valueOf(ref.kind.name).let { kind ->
                types.firstOrNull { it.builtIn == kind }
            }
            is ProcedureRef.Custom -> types.firstOrNull { it.id == ref.id }
        }
    }
}
