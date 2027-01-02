package com.example.dogtracker.ui.voice

import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.parser.Draft
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.ParseResult
import com.example.dogtracker.parser.PhraseParser
import java.time.LocalDate
import java.time.LocalTime

data class ReviewDraft(val draft: Draft, val selected: Boolean = true)

/** Drafts shown for review (ConfirmSheet) or waiting for a missing number (ClarifySheet). */
data class Review(
    val phrase: String,
    val drafts: List<ReviewDraft>,
    val source: EventSource,
    val today: LocalDate,
    val lastWeightGrams: Int?,
    /** The last correction phrase changed nothing; the sheet says so. */
    val correctionMissed: Boolean = false,
) {
    val selectedDrafts: List<Draft> get() = drafts.filter { it.selected }.map { it.draft }

    fun update(index: Int, transform: (Draft) -> Draft) =
        copy(drafts = drafts.mapIndexed { i, item -> if (i == index) item.copy(draft = transform(item.draft)) else item })
}

/** Edits to drafts under review, by voice ("нет, позавчера", "вес восемнадцать и восемь") or by tap. */
object DraftEdits {
    fun withDate(draft: Draft, date: LocalDate?, time: LocalTime?, today: LocalDate): Draft {
        val at = (date ?: draft.at.toLocalDate()).atTime(time ?: draft.at.toLocalTime())
        val future = at.toLocalDate().isAfter(today)
        return draft.copy(
            at = at,
            dateSaid = draft.dateSaid || date != null,
            timeSaid = draft.timeSaid || time != null,
            flags = if (future) draft.flags + DraftFlag.FUTURE else draft.flags - DraftFlag.FUTURE,
        )
    }

    fun withWeight(draft: Draft, grams: Int, rawValue: String?, lastWeightGrams: Int?): Draft {
        val jump = PhraseParser.isWeightJump(grams, lastWeightGrams)
        val flags = draft.flags - DraftFlag.MISSING_VALUE - DraftFlag.WEIGHT_JUMP
        return draft.copy(
            weightGrams = grams,
            rawValue = rawValue,
            flags = if (jump) flags + DraftFlag.WEIGHT_JUMP else flags,
        )
    }

    fun withDrug(draft: Draft, drug: String?): Draft =
        draft.copy(drug = drug?.trim()?.takeIf { it.isNotEmpty() }, flags = draft.flags - DraftFlag.NEW_WORD)

    /** A grooming procedure's note; it replaces a word the parser took for a drug. */
    fun withNote(draft: Draft, note: String?): Draft =
        draft.copy(note = note?.trim()?.takeIf { it.isNotEmpty() }, drug = null, flags = draft.flags - DraftFlag.NEW_WORD)

    /**
     * Applies a phrase said during review to the drafts instead of creating new records.
     * A lone date moves every selected draft; a weight replaces the weight; a procedure
     * already in the list gets its date or drug updated; other procedures and weights are added.
     * Returns null when the phrase changed nothing.
     */
    fun applyCorrection(review: Review, result: ParseResult): Review? {
        var drafts = review.drafts
        var changed = false

        result.dateCorrection?.let { correction ->
            drafts = drafts.map { item ->
                if (item.selected) item.copy(draft = withDate(item.draft, correction.date, correction.time, review.today)) else item
            }
            changed = true
        }

        for (new in result.drafts) {
            val index = drafts.indexOfFirst { item ->
                when (new.kind) {
                    DraftKind.WEIGHT -> item.draft.kind == DraftKind.WEIGHT
                    DraftKind.PROCEDURE -> item.draft.kind == DraftKind.PROCEDURE && item.draft.procedure == new.procedure
                    else -> false
                }
            }
            when {
                // Misheard words during a correction shouldn't turn into notes or profiles.
                new.kind == DraftKind.NOTE || new.kind == DraftKind.PROFILE -> continue
                index >= 0 -> {
                    var draft = drafts[index].draft
                    if (new.kind == DraftKind.WEIGHT) {
                        val grams = new.weightGrams ?: continue
                        draft = withWeight(draft, grams, new.rawValue, review.lastWeightGrams)
                    }
                    if (new.dateSaid || new.timeSaid) {
                        draft = withDate(
                            draft,
                            new.at.toLocalDate().takeIf { new.dateSaid },
                            new.at.toLocalTime().takeIf { new.timeSaid },
                            review.today,
                        )
                    }
                    if (new.drug != null) draft = draft.copy(drug = new.drug, flags = draft.flags + (new.flags intersect setOf(DraftFlag.NEW_WORD)))
                    drafts = drafts.toMutableList().also { it[index] = ReviewDraft(draft) }
                    changed = true
                }
                new.kind == DraftKind.WEIGHT && new.weightGrams == null -> continue
                else -> {
                    drafts = drafts + ReviewDraft(new)
                    changed = true
                }
            }
        }
        return if (changed) review.copy(drafts = drafts, correctionMissed = false) else null
    }
}
