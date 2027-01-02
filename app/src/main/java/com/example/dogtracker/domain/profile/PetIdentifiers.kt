package com.example.dogtracker.domain.profile

/**
 * The microchip and tattoo (brand) numbers from the pet passport, as the user types them or the
 * passport scan reads them. Blank means none.
 */
object PetIdentifiers {
    private val spaces = Regex("""\s+""")

    /** "643 0981 0001 2345" → "643098100012345": a chip number is read by scanners without spaces. */
    fun normalizeChip(text: String): String? = text.replace(spaces, "").uppercase().takeIf { it.isNotEmpty() }

    /** " abc  1234 " → "ABC 1234": letters in a tattoo are capitals; spacing is kept, but single. */
    fun normalizeTattoo(text: String): String? = text.trim().replace(spaces, " ").uppercase().takeIf { it.isNotEmpty() }

    /** "643098100012345" → "643 098 100 012 345", easier to read out and compare with the sticker. */
    fun displayChip(chip: String): String = chip.chunked(3).joinToString(" ")
}
