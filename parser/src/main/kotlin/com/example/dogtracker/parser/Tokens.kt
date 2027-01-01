package com.example.dogtracker.parser

import java.util.Locale

internal enum class TokenKind { WORD, NUMBER, SEPARATOR }

/**
 * A normalized token with its [start, end) position in the original phrase.
 * Number words ("восемнадцать", "twenty one") are merged into one NUMBER token.
 */
internal data class Token(
    val text: String,
    val start: Int,
    val end: Int,
    val kind: TokenKind,
    val value: Double? = null,
    /** "третьего", "14th": a day of month rather than a quantity. */
    val ordinal: Boolean = false,
    /** Written with digits, e.g. "18,6" or "14.03" (needed to tell a date from a decimal). */
    val digits: Boolean = false,
) {
    val isNumber get() = kind == TokenKind.NUMBER
    val intValue: Int? get() = value?.takeIf { it == Math.floor(it) }?.toInt()
}

internal object Tokenizer {
    private val pattern = Regex("""\d+(?:[.,]\d+)?(?:st|nd|rd|th)?|\p{L}+(?:[-'’]\p{L}+)*|[,;.!?]""")

    fun tokenize(original: String): List<Token> {
        val raw = pattern.findAll(original).map { match ->
            val text = normalize(match.value)
            val kind = when {
                text[0].isDigit() -> TokenKind.NUMBER
                text[0].isLetter() -> TokenKind.WORD
                else -> TokenKind.SEPARATOR
            }
            if (kind == TokenKind.NUMBER) {
                val ordinal = text.last().isLetter()
                val number = text.trimEnd { it.isLetter() }
                Token(
                    number, match.range.first, match.range.last + 1, kind,
                    value = number.replace(',', '.').toDouble(), ordinal = ordinal, digits = true,
                )
            } else {
                Token(text, match.range.first, match.range.last + 1, kind)
            }
        }.toList()
        return NumberWords.merge(raw)
    }

    fun normalize(text: String): String = text.lowercase(Locale.ROOT).replace('ё', 'е')
}

/** Converts runs of number words into NUMBER tokens: "двадцать три" → 23, "восемнадцать шестьсот" → 18, 600. */
internal object NumberWords {
    private enum class Cls { UNIT, TEEN, TEN, HUNDRED, THOUSAND }

    private class Word(val value: Int, val cls: Cls, val ordinal: Boolean = false)

    private val words: Map<String, Word> = buildMap {
        fun cardinal(cls: Cls, value: Int, vararg forms: String) = forms.forEach { put(it, Word(value, cls)) }
        fun ordinal(cls: Cls, value: Int, vararg forms: String) = forms.forEach { put(it, Word(value, cls, ordinal = true)) }

        cardinal(Cls.UNIT, 0, "ноль", "нуль", "zero")
        cardinal(Cls.UNIT, 1, "один", "одна", "одно", "одну", "one")
        cardinal(Cls.UNIT, 2, "два", "две", "двух", "two")
        cardinal(Cls.UNIT, 3, "три", "трех", "three")
        cardinal(Cls.UNIT, 4, "четыре", "четырех", "four")
        cardinal(Cls.UNIT, 5, "пять", "пяти", "five")
        cardinal(Cls.UNIT, 6, "шесть", "шести", "six")
        cardinal(Cls.UNIT, 7, "семь", "семи", "seven")
        cardinal(Cls.UNIT, 8, "восемь", "восьми", "eight")
        cardinal(Cls.UNIT, 9, "девять", "девяти", "nine")
        cardinal(Cls.TEEN, 10, "десять", "десяти", "ten")
        cardinal(Cls.TEEN, 11, "одиннадцать", "eleven")
        cardinal(Cls.TEEN, 12, "двенадцать", "twelve")
        cardinal(Cls.TEEN, 13, "тринадцать", "thirteen")
        cardinal(Cls.TEEN, 14, "четырнадцать", "fourteen")
        cardinal(Cls.TEEN, 15, "пятнадцать", "fifteen")
        cardinal(Cls.TEEN, 16, "шестнадцать", "sixteen")
        cardinal(Cls.TEEN, 17, "семнадцать", "seventeen")
        cardinal(Cls.TEEN, 18, "восемнадцать", "eighteen")
        cardinal(Cls.TEEN, 19, "девятнадцать", "nineteen")
        cardinal(Cls.TEN, 20, "двадцать", "twenty")
        cardinal(Cls.TEN, 30, "тридцать", "thirty")
        cardinal(Cls.TEN, 40, "сорок", "forty")
        cardinal(Cls.TEN, 50, "пятьдесят", "fifty")
        cardinal(Cls.TEN, 60, "шестьдесят", "sixty")
        cardinal(Cls.TEN, 70, "семьдесят", "seventy")
        cardinal(Cls.TEN, 80, "восемьдесят", "eighty")
        cardinal(Cls.TEN, 90, "девяносто", "ninety")
        cardinal(Cls.HUNDRED, 100, "сто")
        cardinal(Cls.HUNDRED, 200, "двести")
        cardinal(Cls.HUNDRED, 300, "триста")
        cardinal(Cls.HUNDRED, 400, "четыреста")
        cardinal(Cls.HUNDRED, 500, "пятьсот")
        cardinal(Cls.HUNDRED, 600, "шестьсот")
        cardinal(Cls.HUNDRED, 700, "семьсот")
        cardinal(Cls.HUNDRED, 800, "восемьсот")
        cardinal(Cls.HUNDRED, 900, "девятьсот")
        cardinal(Cls.THOUSAND, 1000, "тысяча", "тысячи", "тысяч", "thousand")

        ordinal(Cls.UNIT, 1, "первого", "первое", "first")
        ordinal(Cls.UNIT, 2, "второго", "второе", "second")
        ordinal(Cls.UNIT, 3, "третьего", "третье", "third")
        ordinal(Cls.UNIT, 4, "четвертого", "четвертое", "fourth")
        ordinal(Cls.UNIT, 5, "пятого", "пятое", "fifth")
        ordinal(Cls.UNIT, 6, "шестого", "шестое", "sixth")
        ordinal(Cls.UNIT, 7, "седьмого", "седьмое", "seventh")
        ordinal(Cls.UNIT, 8, "восьмого", "восьмое", "eighth")
        ordinal(Cls.UNIT, 9, "девятого", "девятое", "ninth")
        ordinal(Cls.TEEN, 10, "десятого", "десятое", "tenth")
        ordinal(Cls.TEEN, 11, "одиннадцатого", "одиннадцатое", "eleventh")
        ordinal(Cls.TEEN, 12, "двенадцатого", "двенадцатое", "twelfth")
        ordinal(Cls.TEEN, 13, "тринадцатого", "тринадцатое", "thirteenth")
        ordinal(Cls.TEEN, 14, "четырнадцатого", "четырнадцатое", "fourteenth")
        ordinal(Cls.TEEN, 15, "пятнадцатого", "пятнадцатое", "fifteenth")
        ordinal(Cls.TEEN, 16, "шестнадцатого", "шестнадцатое", "sixteenth")
        ordinal(Cls.TEEN, 17, "семнадцатого", "семнадцатое", "seventeenth")
        ordinal(Cls.TEEN, 18, "восемнадцатого", "восемнадцатое", "eighteenth")
        ordinal(Cls.TEEN, 19, "девятнадцатого", "девятнадцатое", "nineteenth")
        ordinal(Cls.TEN, 20, "двадцатого", "двадцатое", "twentieth")
        ordinal(Cls.TEN, 30, "тридцатого", "тридцатое", "thirtieth")
    }

    private val hundredEn = "hundred"

    private fun allowedAfter(cls: Cls): Set<Cls> = when (cls) {
        Cls.UNIT, Cls.TEEN -> emptySet()
        Cls.TEN -> setOf(Cls.UNIT)
        Cls.HUNDRED -> setOf(Cls.TEN, Cls.TEEN, Cls.UNIT)
        Cls.THOUSAND -> setOf(Cls.HUNDRED, Cls.TEN, Cls.TEEN, Cls.UNIT)
    }

    fun merge(tokens: List<Token>): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        while (i < tokens.size) {
            val first = tokens[i]
            val firstWord = words[first.text]
            if (first.kind != TokenKind.WORD || (firstWord == null && first.text != hundredEn)) {
                out += first
                i++
                continue
            }
            // Accumulate one number from a run of compatible words.
            var value = 0
            var allowed: Set<Cls> = Cls.entries.toSet()
            var ordinal = false
            var end = i
            var j = i
            while (j < tokens.size) {
                val token = tokens[j]
                if (token.kind != TokenKind.WORD) break
                if (token.text == hundredEn && j > i) {
                    value = value * 100
                    allowed = allowedAfter(Cls.HUNDRED)
                    end = j
                    j++
                    continue
                }
                val word = words[token.text] ?: break
                if (ordinal) break
                if (word.cls == Cls.THOUSAND) {
                    // A multiplier for whatever came before ("восемнадцать тысяч"), once.
                    if (value >= 1000) break
                    value = (if (value == 0) 1 else value) * 1000
                    allowed = allowedAfter(Cls.THOUSAND)
                } else {
                    if (word.cls !in allowed) break
                    value += word.value
                    allowed = allowedAfter(word.cls)
                }
                ordinal = word.ordinal
                end = j
                j++
            }
            if (end < i || (words[tokens[i].text] == null)) {
                out += first
                i++
                continue
            }
            var number = value.toDouble()
            var last = end
            // "восемнадцать с половиной", "eighteen and a half"
            val half = halfLength(tokens, end + 1)
            if (!ordinal && half > 0) {
                number += 0.5
                last = end + half
            }
            out += Token(
                text = tokens.subList(i, last + 1).joinToString(" ") { it.text },
                start = tokens[i].start,
                end = tokens[last].end,
                kind = TokenKind.NUMBER,
                value = number,
                ordinal = ordinal,
            )
            i = last + 1
        }
        return out.mergeDigitHalves()
    }

    /** Number of tokens in "с половиной" / "and a half" starting at [from], or 0. */
    private fun halfLength(tokens: List<Token>, from: Int): Int {
        fun at(k: Int) = tokens.getOrNull(from + k)?.takeIf { it.kind == TokenKind.WORD }?.text
        return when {
            at(0) == "с" && at(1) == Vocabulary.halfRu -> 2
            at(0) == "and" && at(1) == "a" && at(2) == "half" -> 3
            at(0) == "and" && at(1) == "half" -> 2
            else -> 0
        }
    }

    /** "18 с половиной" written with digits. */
    private fun List<Token>.mergeDigitHalves(): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        while (i < size) {
            val token = this[i]
            val half = if (token.isNumber && token.digits && !token.ordinal) halfLength(this, i + 1) else 0
            if (half > 0) {
                out += token.copy(value = token.value!! + 0.5, end = this[i + half].end, digits = false)
                i += half + 1
            } else {
                out += token
                i++
            }
        }
        return out
    }
}
