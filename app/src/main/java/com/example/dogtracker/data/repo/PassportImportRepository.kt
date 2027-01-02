package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventDao
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureTypeDao
import com.example.dogtracker.domain.passport.PassportField
import com.example.dogtracker.domain.passport.PassportReview
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.PassportDraft
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What a passport import changed, so it can be reported and taken back. */
data class PassportImport(
    val eventIds: List<Long>,
    /** The profile before the import; null when no profile field was taken. */
    val previousDog: Dog?,
) {
    val profileChanged get() = previousDog != null
}

/** Turns a reviewed passport scan into profile changes and history records. */
class PassportImportRepository(
    private val dogRepository: DogRepository,
    private val procedureTypeDao: ProcedureTypeDao,
    private val eventDao: EventDao,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) {
    /** The days each built-in procedure was done, local dates: a passport entry on one of them is already recorded. */
    suspend fun recorded(): Map<ProcedureKind, Set<LocalDate>> {
        val dogId = dogRepository.currentDogId()
        val types = procedureTypeDao.observeAll(dogId).first().associateBy { it.id }
        return eventDao.observeAll(dogId).first()
            .filter { it.kind == EventKind.PROCEDURE }
            .mapNotNull { event ->
                val kind = types[event.procedureTypeId]?.builtIn?.let { ProcedureKind.valueOf(it.name) } ?: return@mapNotNull null
                kind to event.at.atZone(zone()).toLocalDate()
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.toSet() }
    }

    suspend fun review(draft: PassportDraft, today: LocalDate): PassportReview =
        PassportReview.from(draft, dogRepository.observeDog().first(), recorded(), today)

    /**
     * Saves the checked fields and the checked, dated treatments in one transaction. A treatment
     * is recorded at noon of its day, as the onboarding's "done on" dates are.
     */
    suspend fun import(review: PassportReview): PassportImport {
        val dog = dogRepository.observeDog().first()
        var updated = dog
        review.fieldsToApply.forEach { field ->
            updated = when (field.field) {
                PassportField.NAME -> updated.copy(name = field.value)
                PassportField.BREED -> updated.copy(breed = field.value)
                PassportField.BIRTH_DATE -> updated.copy(birthDate = LocalDate.parse(field.value), birthDayKnown = true)
                PassportField.CHIP -> updated.copy(chipNumber = PetIdentifiers.normalizeChip(field.value))
                PassportField.TATTOO -> updated.copy(tattooNumber = PetIdentifiers.normalizeTattoo(field.value))
            }
        }

        val types = procedureTypeDao.observeAll(dog.id).first()
        val recorded = recorded()
        val created = now()
        val events = review.treatmentsToSave
            // Recorded meanwhile, or the same entry twice in the review.
            .filter { it.date!! !in recorded[it.kind].orEmpty() }
            .distinctBy { it.kind to it.date }
            .mapNotNull { treatment ->
                val type = types.firstOrNull { it.builtIn?.name == treatment.kind.name } ?: return@mapNotNull null
                Event(
                    dogId = dog.id,
                    kind = EventKind.PROCEDURE,
                    procedureTypeId = type.id,
                    at = treatment.date!!.atTime(LocalTime.NOON).atZone(zone()).toInstant(),
                    drug = treatment.drug,
                    source = EventSource.SCAN,
                    createdAt = created,
                )
            }

        val profileChanged = updated != dog
        val ids = eventDao.importPassport(if (profileChanged) updated else null, events)
        return PassportImport(ids, if (profileChanged) dog else null)
    }

    suspend fun undo(import: PassportImport) = eventDao.undoPassportImport(import.previousDog, import.eventIds)
}
