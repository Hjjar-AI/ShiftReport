package com.hos.rushdpatients.pdf

import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class PdfTextWrappingTest {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f }
    @Test fun longUnbrokenClinicalTextNeverEscapesColumnAfterThousandLines() {
        val text = "W".repeat(1500)
        val width = paint.measureText("W") * 1.1f
        val lines = PdfTextWrapper.wrap(text, paint, width)
        assertEquals(text, lines.joinToString(""))
        assertTrue(lines.size > 1000)
        assertTrue(lines.all { paint.measureText(it) <= width + 0.1f })
    }
    @Test fun narrowColumnsDoNotSplitUtf16SurrogatePairs() {
        val text = "💊".repeat(20)
        val lines = PdfTextWrapper.wrap(text, paint, 1f)
        assertEquals(text, lines.joinToString(""))
        assertTrue(lines.all { !Character.isHighSurrogate(it.last()) && !Character.isLowSurrogate(it.first()) })
    }
    @Test(timeout = 60_000) fun arabicClinicalLinesRetainEveryNonWhitespaceCharacterWithinMeasuredWidth() {
        val texts = listOf("نتيجة تجريبية — مراجعة 12.5 mg\nمتابعة طبية تجريبية ".repeat(20),
            "(12) English ثم عربي ".repeat(20) + "\n\n" + "(12) عربي ثم English ".repeat(20),
            "138 / 4.1\n" + "Hb12.5نتيجة💊".repeat(40))
        for (text in texts) for (width in listOf(80f, 150f, 240f)) {
            val lines = PdfTextWrapper.wrap(text, paint, width)
            assertEquals(text.filterNot(Char::isWhitespace), lines.joinToString("").filterNot(Char::isWhitespace))
            assertTrue(lines.all { paint.measureText(it) <= width + 0.1f })
            if ("\n\n" in text) assertTrue("Explicit blank paragraph was lost", lines.any { it.isEmpty() })
        }
        val seed = 0x52555348
        val random = Random(seed)
        val tokens = listOf("عربي", "English", "123", "١٢٣", "(5 mg)", "َ", "ّ", "💊", "👩‍⚕️",
            " ", "\n", "\n\n", "W".repeat(90), "نتيجة".repeat(20))
        repeat(256) { sample ->
            val raw = buildString { repeat(random.nextInt(0, 81)) { append(tokens[random.nextInt(tokens.size)]) } }
            val text = raw.substring(0, raw.offsetByCodePoints(0, minOf(256, raw.codePointCount(0, raw.length))))
            for (width in listOf(1f, 80f, 150f, 240f)) {
                val context = "seed=$seed sample=$sample width=$width"
                val lines = PdfTextWrapper.wrap(text, paint, width)
                assertEquals(context, text.filterNot(Char::isWhitespace), lines.joinToString("").filterNot(Char::isWhitespace))
                for (line in lines) {
                    assertTrue("Invalid UTF16: $context", line.indices.all { index ->
                        when {
                            Character.isHighSurrogate(line[index]) -> index + 1 < line.length && Character.isLowSurrogate(line[index + 1])
                            Character.isLowSurrogate(line[index]) -> index > 0 && Character.isHighSurrogate(line[index - 1])
                            else -> true
                        }
                    })
                    assertTrue("Line overflow: $context", paint.measureText(line) <= width + .1f ||
                        line.codePointCount(0, line.length) == 1)
                }
                if ("\n\n" in text) assertTrue("Blank paragraph lost: $context", lines.any(String::isEmpty))
            }
        }
    }
    @Test fun invalidColumnWidthsFailExplicitly() {
        listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach { width ->
            assertThrows(IllegalArgumentException::class.java) { PdfTextWrapper.wrap("clinical", paint, width) }
        }
    }
}
