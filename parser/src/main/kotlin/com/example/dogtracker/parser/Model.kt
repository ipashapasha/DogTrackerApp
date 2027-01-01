package com.example.dogtracker.parser

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

enum class Lang { RU, EN }

/** Procedures the app ships with. Names match the app's BuiltInProcedure so it can map by name. */
enum class ProcedureKind { FLEA_TICK, DEWORM, VACCINE, NAILS, BATH }

/** A procedure the user created, recognized by its own words. */
data class CustomProcedure(val id: Long, val keywords: List<String>)

data class ParserDictionary(
    val customProcedures: List<CustomProcedure> = emptyList(),
    /** Drug names already used in the user's records, normalized (lower case, ё→е). */
    val drugs: Set<String> = emptySet(),
) {
    companion object {
        /** Normalizes a word the way the parser compares words, for building [drugs]. */
        fun normalize(word: String): String = Tokenizer.normalize(word.trim())
    }
}

data class ParserContext(
    /** Current moment in the user's time zone: gives today, the time for "now", and the zone. */
    val now: ZonedDateTime,
    val lang: Lang,
    val lastWeightGrams: Int? = null,
    val dictionary: ParserDictionary = ParserDictionary(),
    /** Voice onboarding: the phrase describes the dog ("Арчи, бордер-колли, март 23-го, 18 кило"). */
    val expectProfile: Boolean = false,
) {
    val today: LocalDate get() = now.toLocalDate()
}

sealed interface ProcedureRef {
    data class BuiltIn(val kind: ProcedureKind) : ProcedureRef
    data class Custom(val id: Long) : ProcedureRef
}

enum class DraftKind { PROCEDURE, WEIGHT, NOTE, PROFILE }

enum class Confidence { LOW, MEDIUM, HIGH }

enum class DraftFlag {
    /** The date is after today: for a procedure this is a plan, not a mark. */
    FUTURE,

    /** The drug isn't in the user's dictionary yet. */
    NEW_WORD,

    /** Weight differs from the last one by 10% or more. */
    WEIGHT_JUMP,

    /** A weight phrase without a number ("вес кило"). */
    MISSING_VALUE,

    /** A bare number taken as weight, with no "вес"/"кг" word. */
    IMPLICIT_TYPE,
}

/** Which part of the original text a piece of the draft came from, for highlighting. */
enum class SpanKind { TYPE, DATE, VALUE, DRUG }

/** [start, end) offsets into the original phrase. */
data class Span(val start: Int, val end: Int, val kind: SpanKind)

data class ProfileDraft(
    val name: String?,
    val breed: String?,
    val birthDate: LocalDate?,
    /** False when only month and year were said; [birthDate] is then the 1st of that month. */
    val birthDayKnown: Boolean,
    val weightGrams: Int?,
)

data class Draft(
    val kind: DraftKind,
    val procedure: ProcedureRef? = null,
    /** Local date-time of the event. "Now" when nothing was said. */
    val at: LocalDateTime,
    val dateSaid: Boolean = false,
    val timeSaid: Boolean = false,
    val weightGrams: Int? = null,
    /** The value as spoken when it was converted, e.g. "41 lb". */
    val rawValue: String? = null,
    val drug: String? = null,
    val note: String? = null,
    val profile: ProfileDraft? = null,
    val spans: List<Span> = emptyList(),
    val flags: Set<DraftFlag> = emptySet(),
    val confidence: Confidence = Confidence.HIGH,
)

/** A date and/or time said on its own ("нет, позавчера"): a correction of the draft being reviewed. */
data class DateCorrection(val date: LocalDate?, val time: LocalTime?)

data class ParseResult(
    val drafts: List<Draft>,
    /** The lowest confidence among drafts; LOW when nothing was understood. */
    val confidence: Confidence,
    val dateCorrection: DateCorrection? = null,
)
