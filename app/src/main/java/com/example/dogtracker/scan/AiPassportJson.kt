package com.example.dogtracker.scan

import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.ProcedureKind
import com.example.dogtracker.parser.passport.Found
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.parser.passport.TreatmentDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** The prompt for one passport page and the checks on what the model answers. */
object AiPassportJson {
    /** Asks for JSON only; values as written (Cyrillic kept), null rather than a guess. */
    const val PROMPT = """You read one photographed page of a pet's veterinary passport. It is often bilingual (Russian and English) and partly handwritten.
Return only JSON, with no other text, in exactly this shape:
{"name": string or null, "breed": string or null, "birthDate": "YYYY-MM-DD" or null, "chipNumber": string or null, "tattooNumber": string or null,
 "treatments": [{"kind": "vaccination" or "deworming" or "ticks_fleas", "product": string, "date": "YYYY-MM-DD" or null}]}
Rules:
- Copy values as they are written on the page; keep Russian text in Cyrillic.
- Use null for anything that is not on this page or not legible. Never guess.
- A treatment's date is the day it was given (usually handwritten next to the product sticker), not the expiry date printed on the sticker.
- Dates in the passport are written day.month.year."""

    @Serializable
    private data class Page(
        val name: String? = null,
        val breed: String? = null,
        val birthDate: String? = null,
        val chipNumber: String? = null,
        val tattooNumber: String? = null,
        val treatments: List<Treatment> = emptyList(),
    )

    @Serializable
    private data class Treatment(val kind: String? = null, val product: String? = null, val date: String? = null)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private const val MAX_AGE_YEARS = 30L

    /**
     * What the model said about page [page], checked: nonsense dates, numbers and kinds are
     * dropped. Null when the answer isn't JSON of that shape.
     */
    fun parse(answer: String, page: Int, today: LocalDate): PassportDraft? {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val parsed = try {
            json.decodeFromString<Page>(answer.substring(start, end + 1))
        } catch (e: IllegalArgumentException) {
            return null
        }
        fun <T> found(value: T?) = value?.let { Found(it, Confidence.MEDIUM, page) }
        return PassportDraft(
            name = found(text(parsed.name)),
            breed = found(text(parsed.breed)),
            birthDate = found(date(parsed.birthDate, today)?.takeIf { it.isAfter(today.minusYears(MAX_AGE_YEARS)) }),
            chipNumber = found(parsed.chipNumber?.filter(Char::isDigit)?.takeIf { it.length == CHIP_DIGITS }),
            tattooNumber = found(text(parsed.tattooNumber)?.let(PetIdentifiers::normalizeTattoo)),
            treatments = parsed.treatments.mapNotNull { treatment ->
                val kind = kind(treatment.kind) ?: return@mapNotNull null
                val product = text(treatment.product) ?: return@mapNotNull null
                val date = date(treatment.date, today)
                TreatmentDraft(kind, product, date, date?.year, page)
            },
        )
    }

    private const val CHIP_DIGITS = 15

    /** Models sometimes write "null", "unknown" or "-" instead of null. */
    private fun text(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() !in setOf("null", "none", "unknown", "n/a", "-", "—") }

    private fun date(value: String?, today: LocalDate): LocalDate? {
        val date = try {
            LocalDate.parse(value?.trim() ?: return null)
        } catch (e: DateTimeParseException) {
            return null
        }
        return date.takeIf { !it.isAfter(today) && it.year >= 1990 }
    }

    private fun kind(value: String?): ProcedureKind? {
        val text = value?.lowercase() ?: return null
        return when {
            "vacc" in text || "вакц" in text || "привив" in text -> ProcedureKind.VACCINE
            "worm" in text || "helm" in text || "глист" in text || "гельм" in text -> ProcedureKind.DEWORM
            "tick" in text || "flea" in text || "ecto" in text || "клещ" in text || "блох" in text -> ProcedureKind.FLEA_TICK
            else -> null
        }
    }
}
