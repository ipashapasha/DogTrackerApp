package com.example.dogtracker.ui.voice

import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.parser.DraftFlag
import com.example.dogtracker.parser.DraftKind
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ParserContext
import com.example.dogtracker.parser.PhraseParser
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.ProcedureRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class DraftEditsTest {
    private val now = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC)
    private val today = now.toLocalDate()
    private val context = ParserContext(now = now, lang = Lang.RU, lastWeightGrams = 18_400)

    private fun review(phrase: String) = Review(
        phrase,
        PhraseParser.parse(phrase, context).drafts.map { ReviewDraft(it) },
        EventSource.VOICE,
        today,
        lastWeightGrams = 18_400,
    )

    private fun Review.correct(phrase: String) = DraftEdits.applyCorrection(this, PhraseParser.parse(phrase, context))

    @Test
    fun `a date moved into the future makes a plan and back again`() {
        val draft = review("подстриг когти").drafts.single().draft

        val planned = DraftEdits.withDate(draft, LocalDate.of(2027, 1, 20), null, today)
        assertTrue(DraftFlag.FUTURE in planned.flags)
        assertEquals(LocalTime.NOON, planned.at.toLocalTime())

        val back = DraftEdits.withDate(planned, today.minusDays(1), LocalTime.of(8, 0), today)
        assertFalse(DraftFlag.FUTURE in back.flags)
        assertTrue(back.dateSaid && back.timeSaid)
    }

    @Test
    fun `a lone date skips unchecked drafts`() {
        val start = review("когти и купание").let { it.copy(drafts = listOf(it.drafts[0], it.drafts[1].copy(selected = false))) }

        val corrected = start.correct("нет, позавчера")!!

        assertEquals(today.minusDays(2), corrected.drafts[0].draft.at.toLocalDate())
        assertEquals(today, corrected.drafts[1].draft.at.toLocalDate())
    }

    @Test
    fun `a new weight recomputes the jump`() {
        val corrected = review("клещи и вес 21 кг").correct("вес восемнадцать и восемь")!!
        val weight = corrected.drafts.single { it.draft.kind == DraftKind.WEIGHT }.draft

        assertEquals(18_800, weight.weightGrams)
        assertFalse(DraftFlag.WEIGHT_JUMP in weight.flags)
    }

    @Test
    fun `the same procedure is updated, another one is added`() {
        val start = review("глистогонное")

        val withDrug = start.correct("глистогонное мильбемакс вчера")!!
        assertEquals(1, withDrug.drafts.size)
        assertEquals("мильбемакс", withDrug.drafts.single().draft.drug)
        assertEquals(today.minusDays(1), withDrug.drafts.single().draft.at.toLocalDate())

        val added = withDrug.correct("и когти")!!
        assertEquals(ProcedureRef.BuiltIn(ProcedureKind.NAILS), added.drafts.last().draft.procedure)
    }

    @Test
    fun `misheard words change nothing`() {
        assertNull(review("когти и купание").correct("хромал на переднюю лапу"))
        assertNull(review("когти и купание").correct("вес"))
    }

    @Test
    fun `a typed drug is trimmed and no longer new`() {
        val draft = review("глистогонное три дня назад мильбемакс").drafts.single().draft
        assertTrue(DraftFlag.NEW_WORD in draft.flags)

        val edited = DraftEdits.withDrug(draft, "  дронтал ")
        assertEquals("дронтал", edited.drug)
        assertFalse(DraftFlag.NEW_WORD in edited.flags)
        assertNull(DraftEdits.withDrug(draft, " ").drug)
    }

    @Test
    fun `a grooming note replaces the word taken for a drug`() {
        val draft = review("помыли шампунем").drafts.single().draft
        assertEquals("шампунем", draft.drug)

        val edited = DraftEdits.withNote(draft, " новый шампунь ")
        assertEquals("новый шампунь", edited.note)
        assertNull(edited.drug)
        assertFalse(DraftFlag.NEW_WORD in edited.flags)
    }
}
