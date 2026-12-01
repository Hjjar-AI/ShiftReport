package com.hos.rushdpatients.pdf

import android.graphics.Paint

/**
 * Wraps text into lines that fit within [maxWidth] using the given paint.
 * Splits on whitespace; force-breaks words that are wider than [maxWidth].
 */
object PdfTextWrapper {

    fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        require(maxWidth.isFinite() && maxWidth > 0f) { "عرض النص غير صالح" }
        if (text.isEmpty()) return listOf("")

        val lines = mutableListOf<String>()
        val current = StringBuilder()

        // Preserve explicit newlines
        val paragraphs = text.split('\n')
        for ((pIdx, paragraph) in paragraphs.withIndex()) {
            if (pIdx > 0) {
                if (current.isNotEmpty()) {
                    lines += current.toString()
                    current.clear()
                } else {
                    lines += ""
                }
            }
            val words = paragraph.split(' ').filter { it.isNotEmpty() }
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                } else {
                    if (current.isNotEmpty()) {
                        lines += current.toString()
                        current.clear()
                    }
                    // Force-break a single word that is too wide
                    var remaining = word
                    while (paint.measureText(remaining) > maxWidth && remaining.isNotEmpty()) {
                        var cut = paint.breakText(remaining, true, maxWidth, null).coerceIn(0, remaining.length)
                        if (cut in 1 until remaining.length && Character.isHighSurrogate(remaining[cut - 1]) &&
                            Character.isLowSurrogate(remaining[cut])) cut--
                        // Arabic joining can change a prefix's width after cutting it
                        // out of the word. Measure that actual standalone line again.
                        while (cut > 0 && paint.measureText(remaining, 0, cut) > maxWidth) {
                            cut = remaining.offsetByCodePoints(cut, -1)
                        }
                        // A single code point wider than the column must still advance.
                        if (cut == 0) cut = Character.charCount(remaining.codePointAt(0))
                        lines += remaining.substring(0, cut)
                        remaining = remaining.substring(cut)
                    }
                    if (remaining.isNotEmpty()) current.append(remaining)
                }
            }
        }

        if (current.isNotEmpty()) lines += current.toString()
        return lines.ifEmpty { listOf("") }
    }

    fun lineHeight(paint: Paint, spacingMultiplier: Float = 1f): Float =
        (paint.fontMetrics.bottom - paint.fontMetrics.top) * spacingMultiplier
}
