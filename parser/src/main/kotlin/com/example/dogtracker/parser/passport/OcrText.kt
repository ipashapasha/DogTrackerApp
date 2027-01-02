package com.example.dogtracker.parser.passport

import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

/** Helpers for text that came from OCR of a photo: typos, letters read as digits, broken dates. */
internal object OcrText {
    /** Lower-case words of letters (Latin or Cyrillic) and digits; punctuation splits words. */
    fun words(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }

    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    /** One typo allowed in words of 4+ letters, two in 9+ ("Shephetd", "bith", "Tatoo"). */
    fun similar(word: String, expected: String): Boolean {
        val allowed = when {
            expected.length >= 9 -> 2
            expected.length >= 4 -> 1
            else -> 0
        }
        return distance(word, expected) <= allowed
    }

    /**
     * Whether [word] starts with [stem] ("EURICANAUPVIKAH" starts with "eurican"), allowing a typo
     * only in long stems: in short ones a typo makes another word ("barcode" isn't "bars").
     */
    fun startsLike(word: String, stem: String): Boolean {
        if (word.length < stem.length) return false
        val head = word.take(stem.length)
        return if (stem.length >= 7) distance(head, stem) <= 1 else head == stem
    }

    /** Letters OCR commonly puts in place of digits in handwritten numbers. */
    private val digitLookalikes = mapOf(
        'o' to '0', 'O' to '0', 'D' to '0', 'Q' to '0',
        'l' to '1', 'I' to '1', 'i' to '1', '|' to '1', '!' to '1',
        'Z' to '2', 'z' to '2',
        'S' to '5', 's' to '5',
        'B' to '8',
        'g' to '9', 'q' to '9',
    )

    /** Digits with look-alike letters replaced; anything else becomes a separator. */
    fun digitsLike(text: String): String = buildString {
        text.forEach { c ->
            append(
                when {
                    c.isDigit() -> c
                    c in digitLookalikes -> digitLookalikes.getValue(c)
                    else -> ' '
                },
            )
        }
    }

    private val dayMonthYear = Regex("""(\d{1,2})\s+(\d{1,2})\s+(\d{4}|\d{2})(?!\d)""")
    private val compact = Regex("""(?<!\d)(\d{2})(\d{2})(\d{4})(?!\d)""")
    private val year = Regex("""(?<!\d)((?:19|20)\d{2})(?!\d)""")

    /**
     * A date from handwriting split over lines ("20.1." + "2022"), or at least its year.
     * Dates after [today] or before 1990 are rejected.
     */
    fun date(fragments: List<String>, today: LocalDate): Pair<LocalDate?, Int?> {
        val text = digitsLike(fragments.joinToString(" ")).trim().replace(Regex("""\s+"""), " ")
        val candidates = dayMonthYear.findAll(text).map { it.groupValues.drop(1) } +
            compact.findAll(text).map { it.groupValues.drop(1) }
        for ((d, m, y) in candidates) {
            val fullYear = y.toInt().let { if (y.length == 2) 2000 + it else it }
            val date = try {
                LocalDate.of(fullYear, m.toInt(), d.toInt())
            } catch (e: DateTimeException) {
                continue
            }
            if (!date.isAfter(today) && date.year >= 1990) return date to date.year
        }
        val onlyYear = year.findAll(text).map { it.value.toInt() }.firstOrNull { it in 1990..today.year }
        return null to onlyYear
    }
}
