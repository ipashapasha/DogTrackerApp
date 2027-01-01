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
                // "три дня назад", "3 days ago", "неделю назад", "a week ago"
                relativeAgo(tokens, i) != null -> {
                    val (days, length) = relativeAgo(tokens, i)!!
                    date = today.minusDays(days)
                    consumed += (i until i + length)
                    i += length
                    continue
                }
                token.kind == TokenKind.WORD && text in Vocabulary.weekdays -> {
                    val day = Vocabulary.weekdays.getValue(text)
                    date = today.with(TemporalAdjusters.previousOrSame(day))
                    consumed += i
                    // "в понедельник", "on Monday", "last Monday"
                    if (word(i - 1) in setOf("в", "во", "on", "last")) consumed += i - 1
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

    /** (days back, token count) for "N дней назад" / "N days ago" / "неделю назад" / "a week ago". */
    private fun relativeAgo(tokens: List<Token>, i: Int): Pair<Long, Int>? {
        fun word(k: Int) = tokens.getOrNull(k)?.takeIf { it.kind == TokenKind.WORD }?.text
        val token = tokens[i]
        val (count, unitIndex) = when {
            token.isNumber && token.intValue != null -> token.intValue!!.toLong() to i + 1
            token.text == "a" || token.text == "one" -> 1L to i + 1
            token.kind == TokenKind.WORD && (token.text in Vocabulary.dayUnits || token.text in Vocabulary.weekUnits) ->
                1L to i
            else -> return null
        }
        val unit = word(unitIndex) ?: return null
        if (word(unitIndex + 1) !in Vocabulary.agoWords) return null
        val days = when (unit) {
            in Vocabulary.dayUnits -> count
            in Vocabulary.weekUnits -> count * 7
            else -> return null
        }
        return days to (unitIndex + 2 - i)
    }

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
