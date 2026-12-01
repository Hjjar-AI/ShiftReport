package com.hos.rushdpatients.util

import com.hos.rushdpatients.testutil.Fixtures
import com.hos.rushdpatients.data.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

import java.time.LocalDateTime
import java.time.ZoneId

class ShiftDateTest {
    @Test fun `shift date switches exactly at 0930 including year boundary`() {
        assertEquals(LocalDate.of(2025, 12, 31), ShiftDate.current(LocalDateTime.of(2026, 1, 1, 9, 29, 59)))
        assertEquals(LocalDate.of(2026, 1, 1), ShiftDate.current(LocalDateTime.of(2026, 1, 1, 9, 30)))
        assertEquals(LocalDate.of(2026, 1, 1), ShiftDate.current(LocalDateTime.of(2026, 1, 1, 23, 59)))
        assertEquals("مناوبة الأربعاء • \u20662025-12-31\u2069",
            ShiftDate.arabicLabel(ShiftDate.current(LocalDateTime.of(2026, 1, 1, 9, 29, 59))))
        assertEquals("مناوبة الخميس • \u20662026-01-01\u2069",
            ShiftDate.arabicLabel(ShiftDate.current(LocalDateTime.of(2026, 1, 1, 9, 30))))
        val weekdays = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
        val originalLocale = java.util.Locale.getDefault()
        try {
            for (locale in listOf(java.util.Locale.ENGLISH, java.util.Locale.forLanguageTag("ar"))) {
                java.util.Locale.setDefault(locale)
                weekdays.forEachIndexed { index, weekday ->
                    val capturedDay = LocalDate.of(2026, 11, 29).plusDays(index.toLong())
                    val label = "مناوبة $weekday • \u2066$capturedDay\u2069"
                    assertEquals(label, ShiftDate.arabicLabel(capturedDay))
                    val summary = com.hos.rushdpatients.domain.report.ReportSummary(1, 1, 0, capturedDay, emptyList())
                    assertTrue(com.hos.rushdpatients.pdf.PdfReportContext.overview(summary).startsWith(label))
                    assertEquals(listOf(label), com.hos.rushdpatients.pdf.PdfReportContext.lines(summary))
                    assertTrue(com.hos.rushdpatients.pdf.PdfReportContext.lines(summary, includeShiftDate = false).isEmpty())
                }
            }
        } finally { java.util.Locale.setDefault(originalLocale) }
    }
    @Test fun `display day boundary is next calendar day at 0930`() {
        val date = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDateTime.of(2024, 3, 1, 9, 30), ShiftDate.endOf(date).atZone(ZoneId.systemDefault()).toLocalDateTime())
    }
    @Test fun `display day boundary uses local calendar rollover across spring and autumn offset changes`() {
        val original = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"))
            for (date in listOf(LocalDate.of(2026, 3, 28), LocalDate.of(2026, 10, 24))) {
                val end = ShiftDate.endOf(date)
                val local = end.atZone(ZoneId.of("Europe/Berlin"))
                assertEquals(date.plusDays(1), local.toLocalDate())
                assertEquals(java.time.LocalTime.of(9, 30), local.toLocalTime())
            }
        } finally { java.util.TimeZone.setDefault(original) }
    }
    @Test fun `timezone switch recomputes display day boundary without rewriting its clinical shift date`() {
        val original = java.util.TimeZone.getDefault()
        val date = LocalDate.of(2026, 1, 1)
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Damascus"))
            val damascus = ShiftDate.endOf(date)
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
            val utc = ShiftDate.endOf(date)
            assertNotEquals(damascus, utc)
            assertEquals(date.plusDays(1).atTime(9, 30).toInstant(java.time.ZoneOffset.UTC), utc)
        } finally { java.util.TimeZone.setDefault(original) }
    }
}
