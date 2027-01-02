package com.example.dogtracker.domain.passport

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import java.time.LocalDate

enum class PassportField { NAME, BREED, BIRTH_DATE, CHIP, TATTOO }

/**
 * A profile field the passport filled. [value] is what gets saved (for the birth date an ISO date);
 * [current] is what the profile has now, shown when it differs. A field is saved only when [apply].
 */
data class FieldReview(
    val field: PassportField,
    val value: String,
    val current: String?,
    /** Handwriting: shown but not applied until the user confirms or edits it. */
    val needsCheck: Boolean,
    val apply: Boolean,
)

/** A vaccination or treatment found in the passport; saved only when [selected] and dated. */
data class TreatmentReview(
    val id: Int,
    val kind: ProcedureKind,
    val drug: String,
    val date: LocalDate?,
    val yearHint: Int?,
    /** The same procedure is already recorded on that day. */
    val alreadyRecorded: Boolean,
    val selected: Boolean,
)

/** The review step of a passport scan: what will change in the profile and the history. */
data class PassportReview(
    val fields: List<FieldReview>,
    val treatments: List<TreatmentReview>,
    val today: LocalDate,
) {
    val isEmpty get() = fields.isEmpty() && treatments.isEmpty()

    val fieldsToApply get() = fields.filter { it.apply && it.value.isNotBlank() }
    val treatmentsToSave get() = treatments.filter { it.selected && it.date != null && !it.alreadyRecorded }
    val canSave get() = fieldsToApply.isNotEmpty() || treatmentsToSave.isNotEmpty()

    fun field(field: PassportField) = fields.firstOrNull { it.field == field }

    companion object {
        /**
         * Builds the review from the [draft], the [dog] as it is and the days each procedure kind
         * was already done ([recorded]). Confident new values are checked; handwriting and values
         * that would overwrite a different one in the profile are not. Treatments without a date,
         * or already recorded, start unchecked.
         */
        fun from(draft: PassportDraft, dog: Dog, recorded: Map<ProcedureKind, Set<LocalDate>>, today: LocalDate): PassportReview {
            val fields = listOfNotNull(
                draft.name?.let { field(PassportField.NAME, it.value, dog.name.ifBlank { null }, it) },
                draft.breed?.let { field(PassportField.BREED, it.value, dog.breed, it) },
                draft.birthDate?.let { field(PassportField.BIRTH_DATE, it.value.toString(), dog.birthDate?.toString(), it) },
                draft.chipNumber?.let { found ->
                    val chip = PetIdentifiers.normalizeChip(found.value) ?: return@let null
                    field(PassportField.CHIP, chip, dog.chipNumber, found)
                },
                draft.tattooNumber?.let { found ->
                    val tattoo = PetIdentifiers.normalizeTattoo(found.value) ?: return@let null
                    field(PassportField.TATTOO, tattoo, dog.tattooNumber, found)
                },
            )
            val treatments = draft.treatments.mapIndexed { index, treatment ->
                val already = treatment.date != null && treatment.date in recorded[treatment.kind].orEmpty()
                TreatmentReview(
                    id = index,
                    kind = treatment.kind,
                    drug = treatment.drug,
                    date = treatment.date,
                    yearHint = treatment.yearHint,
                    alreadyRecorded = already,
                    selected = treatment.date != null && !already,
                )
            }
            return PassportReview(fields, treatments, today)
        }

        private fun field(field: PassportField, value: String, current: String?, found: Found<*>): FieldReview? {
            if (current == value) return null // Nothing would change.
            val needsCheck = found.confidence == Confidence.LOW
            return FieldReview(field, value, current, needsCheck, apply = !needsCheck && current == null)
        }
    }
}

/** The review's edits; each returns the updated review. */
internal object PassportReviewEdits {
    fun toggleField(review: PassportReview, field: PassportField) = review.copy(
        fields = review.fields.map { if (it.field == field) it.copy(apply = !it.apply) else it },
    )

    /** An edited value is what the user wants: it's applied and no longer needs a check. */
    fun editField(review: PassportReview, field: PassportField, value: String) = review.copy(
        fields = review.fields.map {
            if (it.field == field) it.copy(value = value.trim(), apply = value.isNotBlank(), needsCheck = false) else it
        },
    )

    fun toggleTreatment(review: PassportReview, id: Int) = review.updateTreatment(id) { it.copy(selected = !it.selected) }

    /** A date picked or corrected by the user: checked, unless that day is already recorded. */
    fun editTreatment(
        review: PassportReview,
        id: Int,
        kind: ProcedureKind,
        drug: String,
        date: LocalDate?,
        recorded: Map<ProcedureKind, Set<LocalDate>>,
    ) = review.updateTreatment(id) {
        val already = date != null && date in recorded[kind].orEmpty()
        it.copy(kind = kind, drug = drug.trim().ifEmpty { it.drug }, date = date, alreadyRecorded = already, selected = date != null && !already)
    }

    private fun PassportReview.updateTreatment(id: Int, change: (TreatmentReview) -> TreatmentReview) =
        copy(treatments = treatments.map { if (it.id == id) change(it) else it })
}
