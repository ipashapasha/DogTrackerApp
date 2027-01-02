package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.Confidence
import java.time.LocalDate

/**
 * Combines what text recognition found ([ocr]) with what the on-device language model read from
 * the same pages ([ai]). OCR is sure of print: stickers, the chip barcode, breeds matched to the
 * list. The model reads handwriting and Cyrillic, but may be wrong, so its values come with
 * medium confidence and everything still goes through the review.
 */
object PassportMerge {
    fun merge(ocr: PassportDraft, ai: PassportDraft): PassportDraft = PassportDraft(
        name = ai.name ?: ocr.name,
        // A breed matched to the list beats the model; otherwise the model read it as written.
        breed = ocr.breed?.takeIf { it.confidence == Confidence.HIGH } ?: ai.breed ?: ocr.breed,
        birthDate = ai.birthDate ?: ocr.birthDate,
        chipNumber = ocr.chipNumber?.takeIf { it.confidence == Confidence.HIGH } ?: ai.chipNumber ?: ocr.chipNumber,
        tattooNumber = ai.tattooNumber ?: ocr.tattooNumber,
        treatments = treatments(ocr.treatments, ai.treatments),
    )

    /**
     * The model reads one page at a time: profile fields come from the first page that has them,
     * treatments from all pages, a dated one photographed twice kept once.
     */
    fun combinePages(pages: List<PassportDraft>): PassportDraft {
        val seen = mutableSetOf<Triple<Any, String, LocalDate>>()
        return PassportDraft(
            name = pages.firstNotNullOfOrNull { it.name },
            breed = pages.firstNotNullOfOrNull { it.breed },
            birthDate = pages.firstNotNullOfOrNull { it.birthDate },
            chipNumber = pages.firstNotNullOfOrNull { it.chipNumber },
            tattooNumber = pages.firstNotNullOfOrNull { it.tattooNumber },
            treatments = pages.flatMap { it.treatments }.filter { t -> t.date == null || seen.add(Triple(t.kind, brand(t.drug), t.date)) },
        )
    }

    /**
     * OCR's treatments, with dates the model read filling those OCR couldn't; then what only the
     * model found. A model entry matches an OCR one on the same page, of the same kind and product.
     */
    private fun treatments(ocr: List<TreatmentDraft>, ai: List<TreatmentDraft>): List<TreatmentDraft> {
        val unused = ai.toMutableList()
        fun take(predicate: (TreatmentDraft) -> Boolean): TreatmentDraft? =
            unused.firstOrNull(predicate)?.also { unused.remove(it) }

        val merged = ocr.map { found ->
            val sameProduct = { other: TreatmentDraft -> other.page == found.page && other.kind == found.kind && sameProduct(other.drug, found.drug) }
            if (found.date != null) {
                // Already dated: drop the model's copy of it.
                take { sameProduct(it) && it.date == found.date }
                found
            } else {
                val dated = take { sameProduct(it) && it.date != null && (found.yearHint == null || it.date.year == found.yearHint) }
                if (dated != null) found.copy(date = dated.date, yearHint = dated.date?.year) else found
            }
        }
        val dated = mutableSetOf<Triple<Any, String, LocalDate>>()
        merged.forEach { t -> t.date?.let { dated += Triple(t.kind, brand(t.drug), it) } }
        // What only the model found, unless it's a dated entry OCR already has (on another page).
        val extra = unused.filter { t -> t.date == null || Triple(t.kind, brand(t.drug), t.date) !in dated }
        return merged + extra
    }

    /** The product's first word, as the brand: "Nobivac Rabies" and "NOBIVAC® RL" are both "nobivac". */
    private fun brand(drug: String) = OcrText.words(drug).firstOrNull().orEmpty()

    private fun sameProduct(a: String, b: String): Boolean {
        val first = brand(a)
        val second = brand(b)
        if (first.isEmpty() || second.isEmpty()) return false
        val (short, long) = if (first.length <= second.length) first to second else second to first
        return OcrText.startsLike(long, short) || OcrText.similar(first, second)
    }
}
