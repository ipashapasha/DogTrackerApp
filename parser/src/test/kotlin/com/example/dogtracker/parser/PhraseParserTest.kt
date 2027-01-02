package com.example.dogtracker.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Cases that need more than the table checks: profile, corrections, spans, custom words. */
class PhraseParserTest {
    private val now = PhraseTableTest.NOW
    private val context = ParserContext(now = now, lang = Lang.RU)

    @Test
    fun `profile phrase from onboarding`() {
        // Арчи бордер-колли март двадцать третьего восемнадцать кило → PROFILE: имя, порода, 2023-03, 18.0
        val result = PhraseParser.parse(
            "Арчи бордер-колли март двадцать третьего восемнадцать кило",
            context.copy(expectProfile = true),
        )

        val profile = result.drafts.single().profile!!
        assertEquals("Арчи", profile.name)
        assertEquals("бордер-колли", profile.breed)
        assertEquals(LocalDate.of(2023, 3, 1), profile.birthDate)
        assertFalse(profile.birthDayKnown)
        assertEquals(18_000, profile.weightGrams)
    }

    @Test
    fun `profile with a full birth date`() {
        val profile = PhraseParser.parse("Бим, лабрадор, 14 мая 2020 года, 30 кг", context.copy(expectProfile = true))
            .drafts.single().profile!!

        assertEquals("Бим", profile.name)
        assertEquals("лабрадор", profile.breed)
        assertEquals(LocalDate.of(2020, 5, 14), profile.birthDate)
        assertTrue(profile.birthDayKnown)
        assertEquals(30_000, profile.weightGrams)
    }

    @Test
    fun `profile phrase as people say it`() {
        // The phrase from the onboarding mockup.
        val profile = PhraseParser.parse(
            "Арчи, бордер-колли, родился в марте двадцать третьего, весит восемнадцать четыреста",
            context.copy(expectProfile = true),
        ).drafts.single().profile!!

        assertEquals("Арчи", profile.name)
        assertEquals("бордер-колли", profile.breed)
        assertEquals(LocalDate.of(2023, 3, 1), profile.birthDate)
        assertFalse(profile.birthDayKnown)
        assertEquals(18_400, profile.weightGrams)

        val named = PhraseParser.parse("зовут Бим, порода лабрадор", context.copy(expectProfile = true)).drafts.single().profile!!
        assertEquals("Бим", named.name)
        assertEquals("лабрадор", named.breed)
    }

    @Test
    fun `date alone is a correction`() {
        // «нет, позавчера» during review changes the draft's date instead of creating a record.
        val result = PhraseParser.parse("нет, позавчера", context)

        assertTrue(result.drafts.isEmpty())
        assertEquals(DateCorrection(now.toLocalDate().minusDays(2), null), result.dateCorrection)
    }

    @Test
    fun `a date ahead is a correction too`() {
        val result = PhraseParser.parse("нет, через два дня", context)

        assertTrue(result.drafts.isEmpty())
        assertEquals(DateCorrection(now.toLocalDate().plusDays(2), null), result.dateCorrection)
    }

    @Test
    fun `date and part of day correction`() {
        val result = PhraseParser.parse("нет, вчера вечером", context)
        assertEquals(DateCorrection(now.toLocalDate().minusDays(1), LocalTime.of(20, 0)), result.dateCorrection)
    }

    @Test
    fun `weight correction is a regular weight draft`() {
        // «вес восемнадцать и восемь» during review replaces the weight value.
        val draft = PhraseParser.parse("вес восемнадцать и восемь", context).drafts.single()
        assertEquals(DraftKind.WEIGHT, draft.kind)
        assertEquals(18_800, draft.weightGrams)
    }

    @Test
    fun `pounds keep the spoken value`() {
        val draft = PhraseParser.parse("weight 41 pounds", context.copy(lang = Lang.EN)).drafts.single()
        assertEquals("41 lb", draft.rawValue)
        assertEquals(18_597, draft.weightGrams)
    }

    @Test
    fun `spans cover type, date, value and drug`() {
        val phrase = "дал таблетку от клещей вчера вечером, вес восемнадцать шестьсот"
        val drafts = PhraseParser.parse(phrase, context).drafts

        fun spanTexts(draft: Draft, kind: SpanKind) = draft.spans.filter { it.kind == kind }.map { phrase.substring(it.start, it.end) }
        assertEquals(listOf("клещей"), spanTexts(drafts[0], SpanKind.TYPE))
        assertEquals(listOf("вчера вечером"), spanTexts(drafts[0], SpanKind.DATE))
        assertEquals(listOf("вес"), spanTexts(drafts[1], SpanKind.TYPE))
        assertEquals(listOf("восемнадцать шестьсот"), spanTexts(drafts[1], SpanKind.VALUE))

        val drugPhrase = "глистогонное три дня назад мильбемакс"
        val drug = PhraseParser.parse(drugPhrase, context).drafts.single()
        assertEquals(listOf("мильбемакс"), drug.spans.filter { it.kind == SpanKind.DRUG }.map { drugPhrase.substring(it.start, it.end) })
        assertEquals(listOf("три дня назад"), drug.spans.filter { it.kind == SpanKind.DATE }.map { drugPhrase.substring(it.start, it.end) })
    }

    @Test
    fun `custom procedure from the user's dictionary`() {
        val dictionary = ParserDictionary(customProcedures = listOf(CustomProcedure(42, listOf("уши"))))
        val draft = PhraseParser.parse("почистили уши", context.copy(dictionary = dictionary)).drafts.single()

        assertEquals(DraftKind.PROCEDURE, draft.kind)
        assertEquals(ProcedureRef.Custom(42), draft.procedure)
    }

    @Test
    fun `said date and time are reported`() {
        val said = PhraseParser.parse("искупал вчера вечером", context).drafts.single()
        assertTrue(said.dateSaid)
        assertTrue(said.timeSaid)

        val unsaid = PhraseParser.parse("искупал", context).drafts.single()
        assertFalse(unsaid.dateSaid)
        assertFalse(unsaid.timeSaid)
    }

    @Test
    fun `nothing understood gives no drafts`() {
        assertEquals(Confidence.LOW, PhraseParser.parse("", context).confidence)
        assertEquals(Confidence.LOW, PhraseParser.parse("   ,  ", context).confidence)
        val fillersOnly = PhraseParser.parse("ну нет", context)
        assertTrue(fillersOnly.drafts.isEmpty())
        assertNull(fillersOnly.dateCorrection)
    }

    @Test
    fun `numbers written as words`() {
        fun grams(phrase: String) = PhraseParser.parse(phrase, context).drafts.single().weightGrams
        assertEquals(23_000, grams("вес двадцать три кило"))
        assertEquals(18_600, grams("вес восемнадцать тысяч шестьсот грамм"))
        assertEquals(9_500, grams("вес девять с половиной"))
        assertEquals(12_500, grams("weight twelve and a half kg"))
    }

    @Test
    fun `odd recognizer output does not crash`() {
        val phrases = listOf(
            "и и и", "вес и", "18 и", "и 6", "март", ",,,", "tick tick", "вес 0", "14.13", "31 февраля",
            "вес -5", "a week", "назад", "три", "сто", "hundred", "с половиной", "and a half", "вчера вчера",
            "клещи, , , вес", "когти и и купание", "14 марта 1800", "вес 999999", "ё ё ё", "🐶 вес 18",
        )
        phrases.forEach { phrase ->
            PhraseParser.parse(phrase, context)
            PhraseParser.parse(phrase, context.copy(expectProfile = true))
        }
    }
}
