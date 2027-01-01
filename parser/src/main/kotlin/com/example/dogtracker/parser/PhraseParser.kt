package com.example.dogtracker.parser

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Turns a recognized phrase into record drafts. Pure Kotlin, no Android, no network.
 * See docs/design-handoff.md ("PhraseParser") for the rules and the test table.
 */
object PhraseParser {

    private const val KG_PER_LB = 0.45359237

    /** Above this a bare number is grams ("18600" → 18.6 kg). */
    private const val MAX_KG = 200.0

    private sealed interface Target {
        data class Procedure(val ref: ProcedureRef) : Target
        data object Weight : Target
    }

    private class TypeMatch(val index: Int, val target: Target, val isDrug: Boolean, val isUnit: Boolean)

    private class Part(val indices: List<Int>, val matches: List<TypeMatch>) {
        val target get() = matches.firstOrNull()?.target
    }

    fun parse(text: String, context: ParserContext): ParseResult {
        val tokens = Tokenizer.tokenize(text)
        if (tokens.none { it.kind != TokenKind.SEPARATOR }) return ParseResult(emptyList(), Confidence.LOW)
        if (context.expectProfile) return parseProfile(text, tokens, context)

        val matches = findTypes(tokens, context.dictionary)
        if (matches.isEmpty()) return parseWithoutType(text, tokens, context)

        val parts = split(tokens, matches)
        val dateInfos = parts.map { part ->
            val partTokens = part.indices.map { tokens[it] }
            val info = Dates.extract(partTokens, context.today, allowNumericDate = part.target != Target.Weight)
            // Map consumed positions back to phrase-level token indices.
            info.copy(consumed = info.consumed.map { part.indices[it] }.toSet())
        }

        val drafts = parts.mapIndexed { i, part ->
            val own = dateInfos[i]
            // A date said once applies to the other records of the phrase ("клещи вчера, вес 18 и 6").
            val effective = if (!own.isEmpty) own else nearestDate(dateInfos, i) ?: own
            buildDraft(text, tokens, part, own.consumed, effective, context)
        }

        val overall = drafts.minOf { it.confidence }
            .let { if (drafts.size > 1) minOf(it, Confidence.MEDIUM) else it }
        return ParseResult(drafts, overall)
    }

    // region Types

    private fun findTypes(tokens: List<Token>, dictionary: ParserDictionary): List<TypeMatch> {
        val matches = mutableListOf<TypeMatch>()
        val weakNails = mutableListOf<Int>()
        tokens.forEachIndexed { i, token ->
            if (token.kind != TokenKind.WORD) return@forEachIndexed
            val text = token.text

            dictionary.customProcedures.firstOrNull { custom -> custom.keywords.any { matchesKeyword(text, it) } }
                ?.let {
                    matches += TypeMatch(i, Target.Procedure(ProcedureRef.Custom(it.id)), isDrug = false, isUnit = false)
                    return@forEachIndexed
                }

            for ((kind, stems) in Vocabulary.procedureStems) {
                val stem = stems.firstOrNull { matchesStem(text, it) } ?: continue
                matches += TypeMatch(i, Target.Procedure(ProcedureRef.BuiltIn(kind)), stem.isDrug, isUnit = false)
                return@forEachIndexed
            }
            if (Vocabulary.weightStems.any { matchesStem(text, it, verbPrefixes = false) }) {
                matches += TypeMatch(i, Target.Weight, isDrug = false, isUnit = isWeightUnit(text))
                return@forEachIndexed
            }
            if (matchesStem(text, Vocabulary.nailsWeakStem)) weakNails += i
        }

        // "подстриг" means nails next to "когти" or when nothing else was named.
        val procedures = matches.filter { it.target is Target.Procedure }
        val nails = Target.Procedure(ProcedureRef.BuiltIn(ProcedureKind.NAILS))
        if (weakNails.isNotEmpty() && (procedures.isEmpty() || procedures.all { it.target == nails })) {
            weakNails.forEach { matches += TypeMatch(it, nails, isDrug = false, isUnit = false) }
        }
        return matches.sortedBy { it.index }
    }

    private fun matchesStem(text: String, stem: Vocabulary.Stem, verbPrefixes: Boolean = true): Boolean =
        if (stem.exact) {
            text == stem.text
        } else if (verbPrefixes) {
            Vocabulary.verbPrefixes.any { text.startsWith(it + stem.text) }
        } else {
            text.startsWith(stem.text)
        }

    /** Crude stemming for user words: "ушей" matches "уши" via the shared start. */
    private fun matchesKeyword(text: String, keyword: String): Boolean {
        val normalized = Tokenizer.normalize(keyword.trim())
        if (normalized.isEmpty()) return false
        val stem = if (normalized.length > 4) normalized.dropLast(2) else normalized
        return text.startsWith(stem)
    }

    private fun isWeightUnit(text: String) =
        (Vocabulary.poundStems + Vocabulary.gramStems).any { matchesStem(text, it, verbPrefixes = false) } ||
            text == "кг" || text == "kg" || text.startsWith("кило") || text.startsWith("kilo")

    // endregion

    // region Splitting

    /**
     * Splits at commas and "и"/"and" (but not "18 и 6"), then at a second, different record type
     * ("когти купание"). Parts that name no type ("мильбемакс", "вчера вечером") join the previous one.
     */
    private fun split(tokens: List<Token>, matches: List<TypeMatch>): List<Part> {
        val matchByIndex = matches.associateBy { it.index }
        val raw = mutableListOf<MutableList<Int>>(mutableListOf())
        tokens.forEachIndexed { i, token ->
            val isConnector = token.kind == TokenKind.WORD && (token.text == "и" || token.text == "and")
            val betweenNumbers = tokens.getOrNull(i - 1)?.isNumber == true && tokens.getOrNull(i + 1)?.isNumber == true
            if (token.kind == TokenKind.SEPARATOR || (isConnector && !betweenNumbers)) {
                if (raw.last().isNotEmpty()) raw += mutableListOf<Int>()
            } else {
                raw.last() += i
            }
        }

        // Split inside a part where a different type starts.
        val byType = mutableListOf<List<Int>>()
        for (part in raw.filter { it.isNotEmpty() }) {
            var current = mutableListOf<Int>()
            var currentTarget: Target? = null
            for ((position, index) in part.withIndex()) {
                val match = matchByIndex[index]
                if (match != null && currentTarget != null && match.target != currentTarget) {
                    // "клещи 18 кг": the number before a unit belongs to the weight.
                    var cut = current.size
                    if (match.isUnit) {
                        while (cut > 0 && (tokens[current[cut - 1]].isNumber || tokens[current[cut - 1]].text in setOf("и", "and"))) cut--
                    }
                    byType += current.subList(0, cut).toList()
                    current = current.subList(cut, current.size).toMutableList()
                    currentTarget = match.target
                }
                if (match != null && currentTarget == null) currentTarget = match.target
                current += index
                if (position == part.lastIndex) byType += current.toList()
            }
        }

        // Attach parts without a type to a neighbor; merge consecutive parts of the same type.
        val parts = byType.filter { it.isNotEmpty() }.map { indices -> Part(indices, indices.mapNotNull(matchByIndex::get)) }
        val merged = mutableListOf<Part>()
        val pending = mutableListOf<Int>()
        for (part in parts) {
            val last = merged.lastOrNull()
            when {
                part.target == null && last == null -> pending += part.indices
                part.target == null -> merged[merged.lastIndex] = Part(last!!.indices + part.indices, last.matches)
                last != null && last.target == part.target ->
                    merged[merged.lastIndex] = Part(last.indices + part.indices, last.matches + part.matches)
                else -> {
                    merged += Part(pending + part.indices, part.matches)
                    pending.clear()
                }
            }
        }
        return merged
    }

    private fun nearestDate(infos: List<DateInfo>, index: Int): DateInfo? =
        (index - 1 downTo 0).firstNotNullOfOrNull { infos[it].takeUnless(DateInfo::isEmpty) }
            ?: (index + 1 until infos.size).firstNotNullOfOrNull { infos[it].takeUnless(DateInfo::isEmpty) }

    // endregion

    // region Drafts

    private fun buildDraft(
        text: String,
        tokens: List<Token>,
        part: Part,
        ownDateTokens: Set<Int>,
        date: DateInfo,
        context: ParserContext,
    ): Draft {
        val spans = mutableListOf<Span>()
        val flags = mutableSetOf<DraftFlag>()
        ownDateTokens.forEach { spans += span(tokens[it], SpanKind.DATE) }

        val at = resolveTime(date, context)
        if (date.date != null && date.date.isAfter(context.today)) flags += DraftFlag.FUTURE

        return when (val target = part.target!!) {
            Target.Weight -> {
                part.matches.forEach { spans += span(tokens[it.index], SpanKind.TYPE) }
                val weight = readWeight(tokens, part.indices.filter { it !in ownDateTokens })
                weight?.used?.forEach { spans += span(tokens[it], SpanKind.VALUE) }
                if (weight == null) {
                    flags += DraftFlag.MISSING_VALUE
                } else if (isWeightJump(weight.grams, context.lastWeightGrams)) {
                    flags += DraftFlag.WEIGHT_JUMP
                }
                Draft(
                    kind = DraftKind.WEIGHT,
                    at = at,
                    dateSaid = date.date != null,
                    timeSaid = date.time != null,
                    weightGrams = weight?.grams,
                    rawValue = weight?.raw,
                    spans = spans.merged(),
                    flags = flags,
                    confidence = confidence(flags),
                )
            }
            is Target.Procedure -> {
                val drug = findDrug(tokens, part, ownDateTokens, context.dictionary)
                part.matches.forEach { match ->
                    spans += span(tokens[match.index], if (match.index == drug?.index) SpanKind.DRUG else SpanKind.TYPE)
                }
                if (drug != null && drug.index !in part.matches.map { it.index }) spans += span(tokens[drug.index], SpanKind.DRUG)
                if (drug != null && drug.name !in context.dictionary.drugs) flags += DraftFlag.NEW_WORD
                Draft(
                    kind = DraftKind.PROCEDURE,
                    procedure = target.ref,
                    at = at,
                    dateSaid = date.date != null,
                    timeSaid = date.time != null,
                    drug = drug?.name,
                    spans = spans.merged(),
                    flags = flags,
                    confidence = confidence(flags),
                )
            }
        }
    }

    private class FoundDrug(val index: Int, val name: String)

    /**
     * A drug is a known drug word (built-in like "мильбемакс" or one from the user's records),
     * or a single unknown word after the procedure ("…от клещей бравекто").
     */
    private fun findDrug(tokens: List<Token>, part: Part, dateTokens: Set<Int>, dictionary: ParserDictionary): FoundDrug? {
        part.matches.firstOrNull { it.isDrug }?.let { return FoundDrug(it.index, tokens[it.index].text) }
        part.indices.firstOrNull { i -> dictionary.drugs.any { matchesKeyword(tokens[i].text, it) } }?.let { i ->
            val name = dictionary.drugs.first { matchesKeyword(tokens[i].text, it) }
            return FoundDrug(i, name)
        }
        val firstType = part.matches.first().index
        val matched = part.matches.map { it.index }.toSet()
        val leftovers = part.indices.filter { i ->
            val token = tokens[i]
            i > firstType && token.kind == TokenKind.WORD && i !in matched && i !in dateTokens &&
                token.text !in Vocabulary.fillers
        }
        return leftovers.singleOrNull()?.let { FoundDrug(it, tokens[it].text) }
    }

    private class Weight(val grams: Int, val raw: String?, val used: List<Int>)

    /** "18,6", "18 и 6", "восемнадцать шестьсот", "18600 грамм", "41 pounds", "восемнадцать с половиной". */
    private fun readWeight(tokens: List<Token>, indices: List<Int>): Weight? {
        val texts = indices.map { tokens[it].text }
        val pounds = texts.any { t -> Vocabulary.poundStems.any { matchesStem(t, it, verbPrefixes = false) } }
        val grams = texts.any { t -> Vocabulary.gramStems.any { matchesStem(t, it, verbPrefixes = false) } }

        val position = indices.indexOfFirst { tokens[it].isNumber && !tokens[it].ordinal }
        if (position < 0) return null
        val first = tokens[indices[position]]
        val next = indices.getOrNull(position + 1)?.let(tokens::get)
        val afterNext = indices.getOrNull(position + 2)?.let(tokens::get)
        val used = mutableListOf(indices[position])

        var value = first.value!!
        when {
            // "18 и 6" → 18.6, "18 и 65" → 18.65
            next != null && next.text in setOf("и", "and") && afterNext?.intValue != null -> {
                val fraction = afterNext.intValue!!
                value += fraction / 10.0.pow(fraction.toString().length)
                used += indices[position + 2]
            }
            // "восемнадцать шестьсот", "18 600" → 18.6
            next?.intValue != null && next.intValue in 100..999 && value < MAX_KG -> {
                value += next.intValue!! / 1000.0
                used += indices[position + 1]
            }
        }
        val spoken = value
        var kg = when {
            pounds -> value * KG_PER_LB
            grams || value > MAX_KG -> value / 1000
            else -> value
        }
        if (kg <= 0) return null
        kg = (kg * 1000).roundToInt() / 1000.0
        val raw = if (pounds) "${formatNumber(spoken)} lb" else null
        return Weight((kg * 1000).roundToInt(), raw, used)
    }

    private fun formatNumber(value: Double): String =
        if (value == Math.floor(value)) value.toInt().toString() else value.toString()

    /** Weight differs from the last one by 10% or more. */
    fun isWeightJump(grams: Int, last: Int?): Boolean = last != null && last > 0 && abs(grams - last) * 10 >= last

    private fun confidence(flags: Set<DraftFlag>): Confidence = when {
        DraftFlag.MISSING_VALUE in flags -> Confidence.LOW
        flags.any { it in setOf(DraftFlag.FUTURE, DraftFlag.NEW_WORD, DraftFlag.WEIGHT_JUMP, DraftFlag.IMPLICIT_TYPE) } ->
            Confidence.MEDIUM
        else -> Confidence.HIGH
    }

    /** No date → now; date without time → that day at the current time of day; time without date → today. */
    private fun resolveTime(date: DateInfo, context: ParserContext): LocalDateTime {
        val now = context.now.toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
        val day: LocalDate = date.date ?: now.toLocalDate()
        val time: LocalTime = date.time ?: now.toLocalTime()
        return day.atTime(time)
    }

    private fun span(token: Token, kind: SpanKind) = Span(token.start, token.end, kind)

    /** Joins adjacent spans of the same kind ("три дня назад" → one span). */
    private fun List<Span>.merged(): List<Span> {
        val sorted = sortedBy { it.start }
        val out = mutableListOf<Span>()
        for (span in sorted) {
            val last = out.lastOrNull()
            if (last != null && last.kind == span.kind && span.start - last.end <= 1) {
                out[out.lastIndex] = last.copy(end = span.end)
            } else {
                out += span
            }
        }
        return out
    }

    // endregion

    // region No type: note, bare weight or a date correction

    private fun parseWithoutType(text: String, tokens: List<Token>, context: ParserContext): ParseResult {
        val date = Dates.extract(tokens, context.today, allowNumericDate = false)
        val leftovers = tokens.indices.filter { i ->
            tokens[i].kind == TokenKind.WORD && i !in date.consumed && tokens[i].text !in Vocabulary.fillers
        }
        val numbers = tokens.indices.filter { tokens[it].isNumber && it !in date.consumed }
        val dateSpans = date.consumed.map { span(tokens[it], SpanKind.DATE) }

        return when {
            // "18 и 6": a bare number in a dog tracker is most likely the weight, but confirm it.
            leftovers.isEmpty() && numbers.isNotEmpty() -> {
                val weight = readWeight(tokens, tokens.indices.filter { it !in date.consumed })
                    ?: return ParseResult(emptyList(), Confidence.LOW)
                val flags = mutableSetOf(DraftFlag.IMPLICIT_TYPE)
                if (isWeightJump(weight.grams, context.lastWeightGrams)) flags += DraftFlag.WEIGHT_JUMP
                if (date.date?.isAfter(context.today) == true) flags += DraftFlag.FUTURE
                val draft = Draft(
                    kind = DraftKind.WEIGHT,
                    at = resolveTime(date, context),
                    dateSaid = date.date != null,
                    timeSaid = date.time != null,
                    weightGrams = weight.grams,
                    rawValue = weight.raw,
                    spans = (dateSpans + weight.used.map { span(tokens[it], SpanKind.VALUE) }).merged(),
                    flags = flags,
                    confidence = confidence(flags),
                )
                ParseResult(listOf(draft), draft.confidence)
            }
            // "нет, позавчера": corrects the date of the draft under review.
            leftovers.isEmpty() && !date.isEmpty ->
                ParseResult(emptyList(), Confidence.LOW, DateCorrection(date.date, date.time))
            leftovers.isEmpty() -> ParseResult(emptyList(), Confidence.LOW)
            // Anything else is a note with the whole text ("хромал на переднюю лапу").
            else -> {
                val flags = if (date.date?.isAfter(context.today) == true) setOf(DraftFlag.FUTURE) else emptySet()
                val draft = Draft(
                    kind = DraftKind.NOTE,
                    at = resolveTime(date, context),
                    dateSaid = date.date != null,
                    timeSaid = date.time != null,
                    note = text.trim(),
                    spans = dateSpans.merged(),
                    flags = flags,
                    confidence = confidence(flags),
                )
                ParseResult(listOf(draft), draft.confidence)
            }
        }
    }

    // endregion

    // region Profile

    /** "Арчи, бордер-колли, март двадцать третьего, восемнадцать кило". */
    private fun parseProfile(text: String, tokens: List<Token>, context: ParserContext): ParseResult {
        val date = Dates.extract(tokens, context.today, allowNumericDate = true, profileMode = true)
        val weightWords = tokens.indices.filter { i ->
            tokens[i].kind == TokenKind.WORD && Vocabulary.weightStems.any { matchesStem(tokens[i].text, it, verbPrefixes = false) }
        }.toSet()
        val weight = readWeight(tokens, tokens.indices.filter { it !in date.consumed })
        val words = tokens.indices.filter { i ->
            tokens[i].kind == TokenKind.WORD && i !in date.consumed && i !in weightWords &&
                tokens[i].text !in Vocabulary.fillers && tokens[i].text !in Vocabulary.profileFillers
        }

        val spans = mutableListOf<Span>()
        date.consumed.forEach { spans += span(tokens[it], SpanKind.DATE) }
        weight?.used?.forEach { spans += span(tokens[it], SpanKind.VALUE) }
        weightWords.forEach { spans += span(tokens[it], SpanKind.TYPE) }

        val name = words.firstOrNull()?.let { i ->
            text.substring(tokens[i].start, tokens[i].end).replaceFirstChar { it.uppercase() }
        }
        val breed = words.drop(1).takeIf { it.isNotEmpty() }
            ?.joinToString(" ") { i -> text.substring(tokens[i].start, tokens[i].end) }

        val draft = Draft(
            kind = DraftKind.PROFILE,
            at = resolveTime(DateInfo(), context),
            profile = ProfileDraft(
                name = name,
                breed = breed,
                birthDate = date.date,
                birthDayKnown = date.date != null && date.dayKnown,
                weightGrams = weight?.grams,
            ),
            spans = spans.merged(),
            // Onboarding always shows the filled fields for review.
            confidence = Confidence.MEDIUM,
        )
        return ParseResult(listOf(draft), draft.confidence)
    }

    // endregion
}
