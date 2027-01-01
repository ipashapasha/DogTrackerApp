package com.example.dogtracker.voice

import com.example.dogtracker.parser.ParseResult

/**
 * The recognizer returns up to 3 hypotheses; each is parsed and the best parse wins.
 * Best = highest confidence; on a tie the recognizer's own order decides (it puts its best guess first).
 * Returns the index of the winner, or null for no hypotheses.
 */
fun pickBestParse(parses: List<ParseResult>): Int? =
    parses.indices.maxWithOrNull(compareBy<Int> { parses[it].confidence }.thenByDescending { it })
