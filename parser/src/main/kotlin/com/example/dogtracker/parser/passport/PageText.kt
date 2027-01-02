package com.example.dogtracker.parser.passport

/**
 * What text recognition found on one photographed passport page: its lines with their position
 * (pixels of the page image, top-left origin) and the values of any barcodes (the chip sticker).
 */
data class PageText(
    val width: Int,
    val height: Int,
    val lines: List<TextLine>,
    val barcodes: List<String> = emptyList(),
)

data class TextLine(val text: String, val box: Box)

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerY get() = (top + bottom) / 2
    val height get() = bottom - top
}
