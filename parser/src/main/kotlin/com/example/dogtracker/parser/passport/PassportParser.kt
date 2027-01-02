package com.example.dogtracker.parser.passport

import com.example.dogtracker.parser.Confidence
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.parser.ProcedureKind
import java.time.LocalDate
import kotlin.math.abs

/**
 * Turns the recognized pages of a pet passport into a [PassportDraft].
 *
 * OCR reads Latin script only, and most entries are handwritten, so the parser leans on what
 * reads well: the English halves of the bilingual labels, products printed on stickers, the chip
 * barcode and breed names written in English. Handwritten values come back with low confidence
 * for the user to check.
 */
object PassportParser {
    private const val ROW_DISTANCE_LINES = 2.5
    private const val LABEL_REACH_LINES = 3.5

    private class Line(val page: Int, val line: TextLine, val words: List<String>) {
        val text get() = line.text
        val box get() = line.box
    }

    fun parse(pages: List<PageText>, today: LocalDate, lang: Lang): PassportDraft {
        val lines = pages.mapIndexed { index, page -> page.lines.map { Line(index, it, OcrText.words(it.text)) } }
        val birthDate = birthDate(lines, today)
        return PassportDraft(
            name = labelValue(lines, PassportVocabulary.name)?.let { (value, page) -> name(value)?.let { Found(it, Confidence.LOW, page) } },
            breed = labelValue(lines, PassportVocabulary.breed)?.let { (value, page) -> breed(value, lang, page) },
            birthDate = birthDate,
            chipNumber = chip(pages, lines),
            tattooNumber = labelValue(lines, PassportVocabulary.tattoo)?.let { (value, page) ->
                tattoo(value)?.let { Found(it, Confidence.LOW, page) }
            },
            treatments = pages.indices.flatMap { treatments(it, pages[it], lines[it], today, birthDate?.value) }.distinctDated(),
        )
    }

    // region Profile

    private fun matches(line: Line, label: PassportVocabulary.Label): Boolean =
        label.words.all { expected -> line.words.any { OcrText.similar(it, expected) } } &&
            line.words.none { word -> label.excluding.any { it == word } }

    private fun isAnyLabel(line: Line) =
        (PassportVocabulary.otherLabels + listOf(
            PassportVocabulary.name, PassportVocabulary.breed, PassportVocabulary.birthDate,
            PassportVocabulary.chip, PassportVocabulary.tattoo,
        )).any { matches(line, it) }

    /**
     * The value of a label: the rest of its line after the English words ("Bred_ Australiab
     * Shephetd"), or else the first line written under it. Returns the text and its page.
     */
    private fun labelValue(pages: List<List<Line>>, label: PassportVocabulary.Label): Pair<String, Int>? {
        for (pageLines in pages) {
            val labelLine = pageLines.firstOrNull { matches(it, label) } ?: continue
            val lower = labelLine.text.lowercase()
            val lastLabelWord = labelLine.words.last { word -> label.words.any { OcrText.similar(word, it) } }
            val rest = lower.substring(lower.lastIndexOf(lastLabelWord) + lastLabelWord.length)
            val restWords = OcrText.words(rest).filter { it !in PassportVocabulary.labelFillers }
            if (restWords.joinToString("").length >= 2) {
                // Keep the original case of what follows the label, without "(tag) number" and the like.
                val start = labelLine.text.length - rest.length
                return labelLine.text.substring(start).replace(leadingFillers, "").trim(' ', '_', ':', '.', ',', '/', '(', ')') to labelLine.page
            }
            val box = labelLine.box
            val below = pageLines
                .filter { it !== labelLine && it.box.top >= box.top + box.height / 2 && it.box.top <= box.bottom + box.height * LABEL_REACH_LINES }
                .filter { it.box.right >= box.left - box.height * 2 && it.box.left <= box.right + box.height * 2 }
                .sortedBy { it.box.top }
                .firstOrNull()
            if (below != null && !isAnyLabel(below)) return below.text.trim() to below.page
        }
        return null
    }

    /** A handwritten name read as Latin letters; only kept when it looks like a word. */
    private fun name(value: String): String? =
        value.trim().takeIf { text -> text.count { it.isLetter() } >= 2 && text.all { it.isLetter() || it in " -'" } }

    private fun breed(value: String, lang: Lang, page: Int): Found<String>? {
        val words = OcrText.words(value).filter { word -> word.all { it.isLetter() } }
        if (words.isEmpty()) return null
        var best: Pair<PassportVocabulary.Breed, Int>? = null
        for (breed in PassportVocabulary.breeds) {
            val expected = breed.en.lowercase()
            val size = expected.split(' ').size
            for (start in 0..(words.size - size).coerceAtLeast(0)) {
                val window = words.drop(start).take(size).joinToString(" ")
                val distance = OcrText.distance(window, expected)
                if (distance <= maxOf(1, expected.length / 7) && (best == null || distance < best.second)) best = breed to distance
            }
        }
        best?.let { (breed, _) -> return Found(if (lang == Lang.RU) breed.ru else breed.en, Confidence.HIGH, page) }
        return name(value)?.let { Found(it, Confidence.LOW, page) }
    }

    private fun birthDate(pages: List<List<Line>>, today: LocalDate): Found<LocalDate>? {
        val (value, page) = labelValue(pages, PassportVocabulary.birthDate) ?: return null
        val date = OcrText.date(listOf(value), today).first ?: return null
        return date.takeIf { it.isAfter(today.minusYears(MAX_AGE_YEARS)) }?.let { Found(it, Confidence.LOW, page) }
    }

    /** From the sticker's barcode when there is one, else 15 digits under the label or anywhere. */
    private fun chip(pages: List<PageText>, lines: List<List<Line>>): Found<String>? {
        pages.forEachIndexed { index, page ->
            page.barcodes.firstOrNull { it.length == CHIP_DIGITS && it.all(Char::isDigit) }?.let { return Found(it, Confidence.HIGH, index) }
        }
        labelValue(lines, PassportVocabulary.chip)?.let { (value, page) ->
            chipDigits(value)?.let { return Found(it, Confidence.MEDIUM, page) }
        }
        lines.flatten().firstNotNullOfOrNull { line -> chipDigits(line.text)?.let { Found(it, Confidence.MEDIUM, line.page) } }
            ?.let { return it }
        return null
    }

    private fun chipDigits(text: String): String? =
        Regex("""\d{$CHIP_DIGITS}""").find(OcrText.digitsLike(text).replace(" ", ""))?.value

    /** Letters and digits, in capitals: "XIT58". */
    private fun tattoo(value: String): String? =
        value.uppercase().filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(Regex("""\s+"""), " ")
            .takeIf { it.length in 2..TATTOO_MAX_LENGTH && it.any(Char::isDigit) }

    // endregion

    // region Treatments

    private class ProductLine(val line: Line, val product: PassportVocabulary.Product, val display: String)

    private fun product(line: Line): ProductLine? {
        val tokens = line.text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        tokens.forEachIndexed { index, token ->
            val word = OcrText.words(token).firstOrNull() ?: return@forEachIndexed
            val product = PassportVocabulary.products.firstOrNull { OcrText.startsLike(word, it.stem) } ?: return@forEachIndexed
            val variants = tokens.drop(index + 1)
                .map { it.trim('®', '™', ',', '.', ';') }
                .takeWhile { it.lowercase() in PassportVocabulary.productVariants || Regex("""[A-Z0-9][A-Z0-9-]{0,5}""").matches(it) }
            return ProductLine(line, product, (listOf(product.display) + variants).joinToString(" "))
        }
        return null
    }

    private fun section(line: Line): ProcedureKind? =
        PassportVocabulary.sections.firstOrNull { (words, _) -> words.all { expected -> line.words.any { OcrText.similar(it, expected) } } }?.second

    private fun isHeading(line: Line) =
        section(line) != null || line.words.any { word -> PassportVocabulary.columnHeadings.any { OcrText.similar(word, it) } }

    /**
     * Each product found on a sticker is one treatment. Its date is what's handwritten in the
     * column to the left of it, in the same row: fragments nearest to it vertically, joined.
     * Dates printed on the sticker itself (expiry, batch) are to the right and never taken.
     */
    private fun treatments(index: Int, page: PageText, lines: List<Line>, today: LocalDate, birth: LocalDate?): List<TreatmentDraft> {
        val sorted = lines.sortedBy { it.box.top }
        val products = sorted.mapNotNull(::product)
        if (products.isEmpty()) return emptyList()
        val headings = sorted.mapNotNull { line -> section(line)?.let { line.box.top to it } }
        val lineHeight = sorted.map { it.box.height }.sorted()[sorted.size / 2].coerceAtLeast(1)
        val productLines = products.map { it.line }.toSet()

        val fragments = products.associateWith { mutableListOf<Line>() }
        sorted.filter { it !in productLines && !isHeading(it) && OcrText.digitsLike(it.text).count(Char::isDigit) >= 2 }
            .forEach { fragment ->
                val nearest = products
                    .filter { fragment.box.right <= it.line.box.left + page.width * LEFT_SLACK }
                    .minByOrNull { abs(it.line.box.centerY - fragment.box.centerY) }
                    ?: return@forEach
                if (abs(nearest.line.box.centerY - fragment.box.centerY) <= lineHeight * ROW_DISTANCE_LINES) {
                    fragments.getValue(nearest) += fragment
                }
            }

        return products.map { found ->
            val section = headings.lastOrNull { (top, _) -> top <= found.line.box.top }?.second
            val kind = when {
                found.product.kind == ProcedureKind.VACCINE -> ProcedureKind.VACCINE
                found.product.alsoOtherKind && section == ProcedureKind.DEWORM -> ProcedureKind.DEWORM
                else -> found.product.kind
            }
            val (date, year) = OcrText.date(fragments.getValue(found).sortedBy { it.box.top }.map { it.text }, today)
            TreatmentDraft(
                kind = kind,
                drug = found.display,
                date = date?.takeIf { birth == null || !it.isBefore(birth) },
                yearHint = year,
                page = index,
            )
        }
    }

    /** The same treatment photographed twice (on two overlapping pages) is kept once. */
    private fun List<TreatmentDraft>.distinctDated(): List<TreatmentDraft> {
        val seen = mutableSetOf<Triple<ProcedureKind, String, LocalDate>>()
        return filter { it.date == null || seen.add(Triple(it.kind, it.drug.lowercase(), it.date)) }
    }

    // endregion

    private val leadingFillers = Regex(
        """^[\s_:.,/()]*(?:(?:${PassportVocabulary.labelFillers.joinToString("|")})\b[\s_:.,/()]*)*""",
        RegexOption.IGNORE_CASE,
    )

    private const val CHIP_DIGITS = 15
    private const val TATTOO_MAX_LENGTH = 12
    private const val MAX_AGE_YEARS = 30L

    /** A date may start a little right of the sticker's left edge. */
    private const val LEFT_SLACK = 0.03
}
