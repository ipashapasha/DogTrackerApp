package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import java.time.LocalDate

/**
 * What the passport pages seem to say. Everything here is a suggestion for the review step:
 * handwriting reads poorly, so [Confidence.LOW] values are shown but not applied by default.
 */
data class PassportDraft(
    val name: Found<String>? = null,
    val breed: Found<String>? = null,
    val birthDate: Found<LocalDate>? = null,
    val chipNumber: Found<String>? = null,
    val tattooNumber: Found<String>? = null,
    /** Vaccinations and parasite treatments, in page order. */
    val treatments: List<TreatmentDraft> = emptyList(),
) {
    val isEmpty get() = name == null && breed == null && birthDate == null && chipNumber == null &&
        tattooNumber == null && treatments.isEmpty()
}

/** A value and how sure the reading is; [page] is its index among the scanned pages. */
data class Found<T>(val value: T, val confidence: Confidence, val page: Int)

data class TreatmentDraft(
    /** VACCINE, DEWORM or FLEA_TICK. */
    val kind: ProcedureKind,
    /** The product as on the sticker: "Nobivac Rabies", "Eurican DHPP2 L". */
    val drug: String,
    /** Null when the handwritten date couldn't be read; the review asks for it. */
    val date: LocalDate?,
    /** The year when only that could be read, to open the date picker near it. */
    val yearHint: Int? = null,
    val page: Int,
)
