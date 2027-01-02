package com.example.dogtracker.parser

import com.example.dogtracker.parser.Confidence.HIGH
import com.example.dogtracker.parser.Confidence.LOW
import com.example.dogtracker.parser.Confidence.MEDIUM
import com.example.dogtracker.parser.ProcedureKind.BATH
import com.example.dogtracker.parser.ProcedureKind.DEWORM
import com.example.dogtracker.parser.ProcedureKind.FLEA_TICK
import com.example.dogtracker.parser.ProcedureKind.NAILS
import com.example.dogtracker.parser.ProcedureKind.VACCINE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * The table from docs/design-handoff.md plus 2–3 rephrasings of each row.
 * "Now" is Friday 1 Jan 2027, 12:00 in Tbilisi, matching the dates in the mockups.
 */
@RunWith(Parameterized::class)
class PhraseTableTest(private val case: Case) {

    @Test
    fun parses() {
        val context = ParserContext(
            now = NOW,
            lang = if (case.phrase.any { it in 'а'..'я' || it in 'А'..'Я' }) Lang.RU else Lang.EN,
            lastWeightGrams = case.lastWeightGrams,
            dictionary = ParserDictionary(drugs = case.knownDrugs),
        )
        val result = PhraseParser.parse(case.phrase, context)

        assertEquals("drafts of «${case.phrase}»", case.drafts.size, result.drafts.size)
        case.drafts.zip(result.drafts).forEach { (expected, actual) -> expected.check(case.phrase, actual) }
        assertEquals("confidence of «${case.phrase}»", case.confidence, result.confidence)
    }

    data class Expected(
        val kind: DraftKind,
        val procedure: ProcedureKind? = null,
        /** Days before today (negative: ahead of it); null = don't check the date. */
        val daysAgo: Long? = 0,
        /** Null = the current time (12:00) should be kept. */
        val time: LocalTime? = null,
        val weightKg: Double? = null,
        val drug: String? = null,
        val note: String? = null,
        val flags: Set<DraftFlag> = emptySet(),
    ) {
        fun check(phrase: String, draft: Draft) {
            val what = "«$phrase» → $draft"
            assertEquals(what, kind, draft.kind)
            procedure?.let { assertEquals(what, ProcedureRef.BuiltIn(it), draft.procedure) }
            daysAgo?.let { assertEquals(what, TODAY.minusDays(it), draft.at.toLocalDate()) }
            assertEquals(what, time ?: NOW.toLocalTime(), draft.at.toLocalTime())
            weightKg?.let { assertTrue(what, abs(it * 1000 - draft.weightGrams!!) <= 50) }
            assertEquals(what, drug, draft.drug)
            note?.let { assertEquals(what, it, draft.note) }
            assertTrue("$what should have $flags", draft.flags.containsAll(flags))
        }
    }

    data class Case(
        val phrase: String,
        val drafts: List<Expected>,
        val confidence: Confidence,
        val lastWeightGrams: Int? = null,
        val knownDrugs: Set<String> = emptySet(),
    ) {
        override fun toString() = phrase
    }

    companion object {
        private val ZONE = ZoneId.of("Asia/Tbilisi")
        val NOW: ZonedDateTime = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, ZONE)
        val TODAY: LocalDate = NOW.toLocalDate()

        private val EVENING = LocalTime.of(20, 0)
        private val MORNING = LocalTime.of(9, 0)
        private val NIGHT = LocalTime.of(23, 0)
        private val FUTURE = setOf(DraftFlag.FUTURE)

        private fun procedure(kind: ProcedureKind, daysAgo: Long? = 0, time: LocalTime? = null, drug: String? = null, flags: Set<DraftFlag> = emptySet()) =
            Expected(DraftKind.PROCEDURE, kind, daysAgo, time, drug = drug, flags = flags)

        private fun weight(kg: Double?, daysAgo: Long? = 0, flags: Set<DraftFlag> = emptySet()) =
            Expected(DraftKind.WEIGHT, daysAgo = daysAgo, weightKg = kg, flags = flags)

        private fun case(phrase: String, confidence: Confidence, vararg drafts: Expected, lastWeight: Int? = null, drugs: Set<String> = emptySet()) =
            Case(phrase, drafts.toList(), confidence, lastWeight, drugs)

        private fun daysBefore(date: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(date, TODAY)

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Case> = listOf(
            // дал таблетку от клещей → FLEA_TICK, сейчас, высокая
            case("дал таблетку от клещей", HIGH, procedure(FLEA_TICK)),
            case("дали таблетку от блох", HIGH, procedure(FLEA_TICK)),
            case("обработали от клещей", HIGH, procedure(FLEA_TICK)),
            case("Дал таблетку от клещей.", HIGH, procedure(FLEA_TICK)),

            // вес восемнадцать шестьсот → WEIGHT 18.6, высокая
            case("вес восемнадцать шестьсот", HIGH, weight(18.6)),
            case("вес 18600 грамм", HIGH, weight(18.6)),
            case("весит 18,6 кг", HIGH, weight(18.6)),
            case("weighs 18.6 kg", HIGH, weight(18.6)),

            // вес 18 и 6 → WEIGHT 18.6
            case("вес 18 и 6", HIGH, weight(18.6)),
            case("вес восемнадцать и шесть", HIGH, weight(18.6)),
            case("вес восемнадцать с половиной", HIGH, weight(18.5)),

            // weight 41 pounds → WEIGHT 18.6 (41 lb)
            case("weight 41 pounds", HIGH, weight(18.6)),
            case("вес 41 фунт", HIGH, weight(18.6)),
            case("weight forty one lbs", HIGH, weight(18.6)),

            // искупал вчера вечером → BATH, вчера 20:00
            case("искупал вчера вечером", HIGH, procedure(BATH, 1, EVENING)),
            case("помыли собаку вчера", HIGH, procedure(BATH, 1)),
            case("bathed him yesterday evening", HIGH, procedure(BATH, 1, EVENING)),

            // подстриг когти → NAILS, сейчас
            case("подстриг когти", HIGH, procedure(NAILS)),
            case("постригли когти утром", HIGH, procedure(NAILS, 0, MORNING)),
            case("trimmed nails", HIGH, procedure(NAILS)),

            // глистогонное три дня назад мильбемакс → DEWORM, сегодня-3, препарат, средняя
            case("глистогонное три дня назад мильбемакс", MEDIUM, procedure(DEWORM, 3, drug = "мильбемакс", flags = setOf(DraftFlag.NEW_WORD))),
            case("дал мильбемакс от глистов позавчера", MEDIUM, procedure(DEWORM, 2, drug = "мильбемакс", flags = setOf(DraftFlag.NEW_WORD))),
            case("дал мильбемакс от глистов позавчера", HIGH, procedure(DEWORM, 2, drug = "мильбемакс"), drugs = setOf("мильбемакс")),
            case("gave dewormer 3 days ago", HIGH, procedure(DEWORM, 3)),
            case("глистогонное неделю назад", HIGH, procedure(DEWORM, 7)),

            // когти и купание → NAILS + BATH, средняя
            case("когти и купание", MEDIUM, procedure(NAILS), procedure(BATH)),
            case("подстриг когти, искупал", MEDIUM, procedure(NAILS), procedure(BATH)),
            case("nails and bath", MEDIUM, procedure(NAILS), procedure(BATH)),

            // дал таблетку от клещей вчера, вес 18 и 6 → FLEA_TICK вчера + WEIGHT 18.6 вчера, средняя
            case("дал таблетку от клещей вчера, вес 18 и 6", MEDIUM, procedure(FLEA_TICK, 1), weight(18.6, 1)),
            case("вчера клещи и вес восемнадцать шестьсот", MEDIUM, procedure(FLEA_TICK, 1), weight(18.6, 1)),
            case("gave flea pill yesterday and weight 41 pounds", MEDIUM, procedure(FLEA_TICK, 1), weight(18.6, 1)),

            // прививка от бешенства 14 марта → VACCINE, future=true, средняя
            case("прививка от бешенства 14 марта", MEDIUM, procedure(VACCINE, daysBefore(LocalDate.of(2027, 3, 14)), flags = setOf(DraftFlag.FUTURE))),
            case("rabies shot on March 14", MEDIUM, procedure(VACCINE, daysBefore(LocalDate.of(2027, 3, 14)), flags = setOf(DraftFlag.FUTURE))),
            case("сделали прививку вчера", HIGH, procedure(VACCINE, 1)),
            case("прививка 20 декабря", HIGH, procedure(VACCINE, daysBefore(LocalDate.of(2026, 12, 20)))),

            // хромал на переднюю лапу → NOTE
            case("хромал на переднюю лапу", HIGH, Expected(DraftKind.NOTE, note = "хромал на переднюю лапу")),
            case("вчера ночью чесался", HIGH, Expected(DraftKind.NOTE, daysAgo = 1, time = NIGHT, note = "вчера ночью чесался")),
            case("limping on the front paw", HIGH, Expected(DraftKind.NOTE, note = "limping on the front paw")),

            // gave flea pill yesterday → FLEA_TICK, вчера
            case("gave flea pill yesterday", HIGH, procedure(FLEA_TICK, 1)),
            case("day before yesterday gave flea pill", HIGH, procedure(FLEA_TICK, 2)),
            case("tick treatment last Monday", HIGH, procedure(FLEA_TICK, 4)),

            // вес двадцать кило (при прошлом 18.4) → weightJump. The rule says ≥ 10%: 20 vs 18.4 is 8.7%, so no jump.
            case("вес двадцать кило", HIGH, weight(20.0), lastWeight = 18_400),
            case("вес двадцать один кило", MEDIUM, weight(21.0, flags = setOf(DraftFlag.WEIGHT_JUMP)), lastWeight = 18_400),
            case("вес 16 кг", MEDIUM, weight(16.0, flags = setOf(DraftFlag.WEIGHT_JUMP)), lastWeight = 18_400),

            // вес кило → WEIGHT без числа, низкая
            case("вес кило", LOW, weight(null, flags = setOf(DraftFlag.MISSING_VALUE))),
            case("вес", LOW, weight(null, flags = setOf(DraftFlag.MISSING_VALUE))),

            // Dates and other variants
            case("в понедельник искупал", HIGH, procedure(BATH, 4)),
            case("клещи в среду", HIGH, procedure(FLEA_TICK, 2)),
            case("искупал 2 дня назад", HIGH, procedure(BATH, 2)),
            case("купание 14.12", HIGH, procedure(BATH, daysBefore(LocalDate.of(2026, 12, 14)))),
            case("дал таблетку от клещей бравекто", MEDIUM, procedure(FLEA_TICK, drug = "бравекто", flags = setOf(DraftFlag.NEW_WORD))),
            case("помыли лапы после прогулки", HIGH, procedure(BATH)),
            case("18 и 6", MEDIUM, weight(18.6, flags = setOf(DraftFlag.IMPLICIT_TYPE))),
            case("клещи 18 кг", MEDIUM, procedure(FLEA_TICK), weight(18.0)),

            // Relative dates ahead of today are plans ("через неделю", "tomorrow"), like a future calendar date.
            case("прививка через неделю", MEDIUM, procedure(VACCINE, -7, flags = FUTURE)),
            case("прививка через две недели", MEDIUM, procedure(VACCINE, -14, flags = FUTURE)),
            case("через 3 дня купание", MEDIUM, procedure(BATH, -3, flags = FUTURE)),
            case("глистогонное через месяц", MEDIUM, procedure(DEWORM, daysBefore(LocalDate.of(2027, 2, 1)), flags = FUTURE)),
            case("прививка через год", MEDIUM, procedure(VACCINE, daysBefore(LocalDate.of(2028, 1, 1)), flags = FUTURE)),
            case("клещи завтра", MEDIUM, procedure(FLEA_TICK, -1, flags = FUTURE)),
            case("купание послезавтра вечером", MEDIUM, procedure(BATH, -2, EVENING, flags = FUTURE)),
            case("прививка в следующий понедельник", MEDIUM, procedure(VACCINE, -3, flags = FUTURE)),
            case("vaccine in a week", MEDIUM, procedure(VACCINE, -7, flags = FUTURE)),
            case("rabies shot in 2 months", MEDIUM, procedure(VACCINE, daysBefore(LocalDate.of(2027, 3, 1)), flags = FUTURE)),
            case("bath tomorrow morning", MEDIUM, procedure(BATH, -1, MORNING, flags = FUTURE)),
            case("nails day after tomorrow", MEDIUM, procedure(NAILS, -2, flags = FUTURE)),
            // "Next Friday" on a Friday is a week ahead, not today.
            case("bath next Friday", MEDIUM, procedure(BATH, -7, flags = FUTURE)),
            case("прививка через неделю, когти вчера", MEDIUM, procedure(VACCINE, -7, flags = FUTURE), procedure(NAILS, 1)),

            // Months and years back.
            case("глистогонное месяц назад", HIGH, procedure(DEWORM, daysBefore(LocalDate.of(2026, 12, 1)))),
            case("прививка год назад", HIGH, procedure(VACCINE, 365)),
            case("dewormer two months ago", HIGH, procedure(DEWORM, daysBefore(LocalDate.of(2026, 11, 1)))),
            // "в понедельник" without "следующий" still means the last one.
            case("прививка в понедельник", HIGH, procedure(VACCINE, 4)),
        )
    }
}
