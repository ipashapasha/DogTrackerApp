package com.example.dogtracker.voice

import com.example.dogtracker.parser.ParseResult

data class PickedParse(val index: Int, val result: ParseResult)

/**
 * The recognizer returns up to 3 hypotheses; each is parsed and the best parse wins.
 * Best = highest confidence; on a tie the recognizer's own order decides (it puts its best guess first).
 */
fun pickBestParse(hypotheses: List<String>, parse: (String) -> ParseResult): PickedParse? =
    hypotheses
        .mapIndexed { index, text -> PickedParse(index, parse(text)) }
        .maxWithOrNull(compareBy<PickedParse> { it.result.confidence }.thenByDescending { it.index })
