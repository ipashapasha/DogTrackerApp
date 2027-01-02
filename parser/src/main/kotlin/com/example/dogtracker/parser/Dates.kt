package com.example.dogtracker.parser

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** What a part of the phrase says about when it happened, and which tokens said it. */
internal data class DateInfo(
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    /** Set in profile mode when only month and year were said. */
    val dayKnown: Boolean = true,
    val consumed: Set<Int> = emptySet(),
) {
    val isEmpty get() = date == null && time == null
}

internal object Dates {
    /** A day and month without a year is taken in the current year, unless that is more than ~6 months ahead. */
    private const val MAX_DAYS_AHEAD = 183L

    /**
     * Finds date and time expressions in [tokens] (indices are into that list).
     * [allowNumericDate] is false for weight phrases, where "18.6" is a number, not 18 June.
     * In [profileMode], "март двадцать третьего" means March 2023 (a birth month), not 23 March.
     */
    fun extract(
        tokens: List<Token>,
        today: LocalDate,
        allowNumericDate: Boolean,
        profileMode: Boolean = false,
    ): DateInfo {
        var date: LocalDate? = null
        var time: LocalTime? = null
        var dayKnown = true
        val consumed = mutableSetOf<Int>()
        fun word(i: Int) = tokens.getOrNull(i)?.takeIf { it.kind == TokenKind.WORD }?.text
        fun number(i: Int) = tokens.getOrNull(i)?.takeIf { it.isNumber }

        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            val text = token.text
            when {
                // "day before yesterday"
                text == "day" && word(i + 1) == "before" && word(i + 2) == "yesterday" -> {
                    date = today.minusDays(2)
                    consumed += listOf(i, i + 1, i + 2)
                    i += 3
                    continue
                }
                // "day after tomorrow"
                text == "day" && word(i + 1) == "after" && word(i + 2) == "tomorrow" -> {
                    date = today.plusDays(2)
                    consumed += listOf(i, i + 1, i + 2)
                    i += 3
                    continue
                }
                // "last night"
                text == "last" && word(i + 1) == "night" -> {
                    date = today.minusDays(1)
                    time = Vocabulary.partsOfDay.getValue("night")
                    consumed += listOf(i, i + 1)
                    i += 2
                    continue
                }
                token.kind == TokenKind.WORD && text in Vocabulary.relativeDays -> {
                    date = today.minusDays(Vocabulary.relativeDays.getValue(text))
                    if (text == "tonight") time = Vocabulary.partsOfDay.getValue("tonight")
                    consumed += i
                }
                // "три дня назад", "a week ago", "через две недели", "in 3 months"
                relative(tokens, i, today) != null -> {
                    val (relativeDate, length) = relative(tokens, i, today)!!
                    date = relativeDate
                    consumed += (i until i + length)
                    i += length
                    continue
                }
                token.kind == TokenKind.WORD && text in Vocabulary.weekdays -> {
                    val day = Vocabulary.weekdays.getValue(text)
                    consumed += i
                    if (word(i - 1) in Vocabulary.nextWords) {
                        // "в следующий понедельник", "next Monday": the first one after today.
                        date = today.with(TemporalAdjusters.next(day))
                        consumed += i - 1
                        if (word(i - 2) in setOf("в", "во", "on")) consumed += i - 2
                    } else {
                        date = today.with(TemporalAdjusters.previousOrSame(day))
                        // "в понедельник", "on Monday", "last Monday"
                        if (word(i - 1) in setOf("в", "во", "on", "last")) consumed += i - 1
                    }
                }
                // "14 марта [2020 года]"
                token.isNumber && word(i + 1)?.let(Vocabulary::month) != null &&
                    token.intValue in 1..31 -> {
                    val month = Vocabulary.month(word(i + 1)!!)!!
                    val (year, yearLength) = yearAfter(tokens, i + 2)
                    date = dayMonth(token.intValue!!, month, year, today)
                    consumed += (i until i + 2 + yearLength)
                    i += 2 + yearLength
                    continue
                }
                // "March 14", "март двадцать третьего" (profile: March 2023), "в марте 2020"
                token.kind == TokenKind.WORD && Vocabulary.month(text) != null -> {
                    val month = Vocabulary.month(text)!!
                    val next = number(i + 1)
                    val n = next?.intValue
                    when {
                        n != null && n >= 1900 -> {
                            date = LocalDate.of(n, month, 1)
                            dayKnown = false
                            consumed += listOf(i, i + 1)
                            if (word(i + 2) in Vocabulary.yearWords) consumed += i + 2
                        }
                        n != null && profileMode && n < 100 -> {
                            val century = if (2000 + n <= today.year) 2000 else 1900
                            date = LocalDate.of(century + n, month, 1)
                            dayKnown = false
                            consumed += listOf(i, i + 1)
                            if (word(i + 2) in Vocabulary.yearWords) consumed += i + 2
                        }
                        n != null && n in 1..31 -> {
                            val (year, yearLength) = yearAfter(tokens, i + 2)
                            date = dayMonth(n, month, year, today)
                            consumed += (i until i + 2 + yearLength)
                        }
                        profileMode -> {
                            date = LocalDate.of(today.year, month, 1).let { if (it.isAfter(today)) it.minusYears(1) else it }
                            dayKnown = false
                            consumed += i
                        }
                    }
                    if (word(i - 1) in setOf("в", "во", "in", "on")) consumed += i - 1
                }
                // "14.03"
                allowNumericDate && token.isNumber && token.digits && numericDate(token.text, today) != null -> {
                    date = numericDate(token.text, today)
                    consumed += i
                }
                token.kind == TokenKind.WORD && text in Vocabulary.partsOfDay -> {
                    time = Vocabulary.partsOfDay.getValue(text)
                    consumed += i
                    // "in the morning"
                    if (word(i - 1) == "the") consumed += i - 1
                    if (word(i - 2) == "in" && word(i - 1) == "the") consumed += i - 2
                }
            }
            i++
        }
        return DateInfo(date, time, dayKnown, consumed)
    }

    /**
     * (date, token count) for an amount of days, weeks, months or years back from today
     * ("N дней назад", "неделю назад", "a month ago") or ahead of it ("через N дней", "через неделю",
     * "in a week", "in 2 months").
     */
    private fun relative(tokens: List<Token>, i: Int, today: LocalDate): Pair<LocalDate, Int>? {
        fun word(k: Int) = tokens.getOrNull(k)?.takeIf { it.kind == TokenKind.WORD }?.text
        val ahead = word(i) in Vocabulary.aheadWords
        val start = if (ahead) i + 1 else i
        val token = tokens.getOrNull(start) ?: return null
        val (count, unitIndex) = when {
            token.isNumber && token.intValue != null -> token.intValue!!.toLong() to start + 1
            token.text == "a" || token.text == "an" || token.text == "one" -> 1L to start + 1
            token.kind == TokenKind.WORD && isUnit(token.text) -> 1L to start
            else -> return null
        }
        val unit = word(unitIndex)?.takeIf(::isUnit) ?: return null
        val length = if (ahead) {
            unitIndex + 1 - i
        } else {
            if (word(unitIndex + 1) !in Vocabulary.agoWords) return null
            unitIndex + 2 - i
        }
        val amount = if (ahead) count else -count
        val date = when (unit) {
            in Vocabulary.dayUnits -> today.plusDays(amount)
            in Vocabulary.weekUnits -> today.plusWeeks(amount)
            in Vocabulary.monthUnits -> today.plusMonths(amount)
            else -> today.plusYears(amount)
        }
        return date to length
    }

    private fun isUnit(text: String) = text in Vocabulary.dayUnits || text in Vocabulary.weekUnits ||
        text in Vocabulary.monthUnits || text in Vocabulary.yearUnits

    /** A 4-digit year (optionally followed by "года") at [from]: (year or null, token count). */
    private fun yearAfter(tokens: List<Token>, from: Int): Pair<Int?, Int> {
        val year = tokens.getOrNull(from)?.takeIf { it.isNumber }?.intValue?.takeIf { it in 1990..2100 }
            ?: return null to 0
        val hasYearWord = tokens.getOrNull(from + 1)?.text in Vocabulary.yearWords
        return year to if (hasYearWord) 2 else 1
    }

    private fun dayMonth(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? = try {
        if (year != null) {
            LocalDate.of(year, month, day)
        } else {
            val candidate = LocalDate.of(today.year, month, day)
            if (candidate.isAfter(today.plusDays(MAX_DAYS_AHEAD))) candidate.minusYears(1) else candidate
        }
    } catch (e: DateTimeException) {
        null
    }

    private val numericDatePattern = Regex("""(\d{1,2})[.,](\d{1,2})""")

    private fun numericDate(text: String, today: LocalDate): LocalDate? {
        val match = numericDatePattern.matchEntire(text) ?: return null
        val day = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        if (day !in 1..31 || month !in 1..12) return null
        return dayMonth(day, month, null, today)
    }
}
