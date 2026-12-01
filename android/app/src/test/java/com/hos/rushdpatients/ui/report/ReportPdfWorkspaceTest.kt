package com.hos.rushdpatients.ui.report

import com.hos.rushdpatients.config.*
import com.hos.rushdpatients.data.repository.SettingsRepository
import com.hos.rushdpatients.data.repository.DisplayPreferencesStore
import com.hos.rushdpatients.ui.theme.*
import com.hos.rushdpatients.domain.report.*
import com.hos.rushdpatients.pdf.*
import com.hos.rushdpatients.testutil.Fixtures
import com.hos.rushdpatients.ui.components.UiStrings
import io.mockk.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReportPdfWorkspaceTest {
    private val directory = Files.createTempDirectory("reviewed_pdf_test_").toFile()
    private val text = mockk<UiStrings> { every { this@mockk.invoke(any(), *anyVararg()) } returns "راجع الملف" }
    private val settings = mockk<SettingsRepository> {
        coEvery { this@mockk.get(any()) } returns null
        coEvery { getBoolean(any(), any()) } returns false
    }
    private val projects = mockk<ProjectConfigStore> { every { current() } returns ProjectConfig() }
    private var selectedDisplay = ThemePreferences()
    private val display = mockk<DisplayPreferencesStore> { coEvery { get() } answers { selectedDisplay } }
    private val workspace = ReportPdfWorkspace(text, mockk(), settings, projects, mockk(), mockk(), mockk(), display)
    private val shift = Fixtures.shift()
    private val actor = Fixtures.doctor()
    private val built = BuiltReport(shift, listOf(Fixtures.patient()), listOf(actor), mapOf(actor.id to actor.fullName),
        ReportSummary(1, 1, 0, shift.date, listOf(actor)), listOf("synthetic"))
    private suspend fun reviewed(snapshot: BuiltReport = built): File {
        val file = File(directory, "reviewed.pdf").apply { writeText("synthetic reviewed artifact") }
        workspace.replaceReview("general", ReviewedPdf(file, workspace.pdfDigest(file), ReportReview.exportFingerprint(snapshot),
            workspace.loadPdfOptions(), PdfStyle.CARDS, snapshot))
        return file
    }
    @After fun cleanup() { directory.deleteRecursively() }
    @Test fun `unreviewed or invalidated PDF cannot be sent`() = runBlocking<Unit> {
        assertThrows(PdfReviewRequiredException::class.java) { runBlocking { workspace.checkedPdf(built) } }
        reviewed()
        workspace.clearReviews()
        assertThrows(PdfReviewRequiredException::class.java) { runBlocking { workspace.checkedPdf(built) } }
    }
    @Test fun `same reviewed artifact passes and modified bytes require another preview`() = runBlocking<Unit> {
        val file = reviewed()
        assertEquals(file, workspace.checkedPdf(built))
        file.appendText("changed bytes")
        assertThrows(PdfReviewRequiredException::class.java) { runBlocking { workspace.checkedPdf(built) } }
    }
    @Test fun `accent or clinical changes invalidate the reviewed artifact`() = runBlocking<Unit> {
        reviewed()
        selectedDisplay = selectedDisplay.copy(preset = AppThemePreset.SYSTEM)
        assertThrows(PdfReviewRequiredException::class.java) { runBlocking { workspace.checkedPdf(built) } }
        selectedDisplay = ThemePreferences()
        assertThrows(ReportChangedSinceReviewException::class.java) { runBlocking {
            workspace.checkedPdf(built.copy(patients = listOf(built.patients.single().copy(labs = "new result"))))
        } }
    }
    @Test fun `missing reviewed file cannot fall back to another artifact`() = runBlocking<Unit> {
        reviewed().delete()
        assertThrows(PdfReviewRequiredException::class.java) { runBlocking { workspace.checkedPdf(built) } }
    }
    @Test fun `retired paper size preference cannot invalidate a fixed A5 reviewed artifact`() = runBlocking<Unit> {
        val file = reviewed()
        coEvery { settings.get(AppConstants.SETTING_PDF_PAPER_SIZE) } returns PdfPaperSize.A4.name
        assertEquals(PdfPaperSize.A5, workspace.loadPdfOptions().paperSize)
        assertEquals(file, workspace.checkedPdf(built))
    }

    @Test fun `PDF accent follows local choices rather than retained encrypted rows`() = runBlocking<Unit> {
        selectedDisplay = ThemePreferences(preset = AppThemePreset.COASTAL)
        coEvery { settings.get(AppConstants.SETTING_APP_THEME) } returns AppThemePreset.SYSTEM.name
        assertEquals(AppThemePreset.COASTAL, workspace.loadPdfOptions().appTheme)
        coVerify(exactly = 0) { settings.get(AppConstants.SETTING_APP_THEME) }
    }
    @Test fun `screen appearance font and spacing do not invalidate readable reviewed PDF`() = runBlocking<Unit> {
        val file = reviewed()
        selectedDisplay = selectedDisplay.copy(appearance = AppAppearance.AMOLED, fontScale = AppFontScale.EXTRA_LARGE,
            uiPreferences = UiPreferences(density = UiDensity.RELAXED, reducedMotion = true))
        assertEquals(file, workspace.checkedPdf(built))
    }
    @Test fun `local preference failure blocks delivery until saved choices are readable`() = runBlocking<Unit> {
        val file = reviewed()
        coEvery { display.get() } throws java.io.IOException("synthetic preferences unavailable")
        assertThrows(java.io.IOException::class.java) { runBlocking { workspace.checkedPdf(built) } }
        assertTrue(file.isFile)
        coEvery { display.get() } answers { selectedDisplay }
        assertEquals(file, workspace.checkedPdf(built))
    }

    @Test fun `captured shift weekday stays with reviewed bytes and changing report day requires review`() = runBlocking<Unit> {
        val before = com.hos.rushdpatients.util.ShiftDate.current(java.time.LocalDateTime.of(2026, 1, 1, 9, 29, 59))
        val after = com.hos.rushdpatients.util.ShiftDate.current(java.time.LocalDateTime.of(2026, 1, 1, 9, 30))
        val captured = built.copy(summary = built.summary.copy(shiftDate = before))
        val file = reviewed(captured)
        val bytes = file.readBytes()
        assertEquals("مناوبة الأربعاء • \u20662025-12-31\u2069", PdfReportContext.lines(captured.summary).single())
        assertEquals("مناوبة الخميس • \u20662026-01-01\u2069", com.hos.rushdpatients.util.ShiftDate.arabicLabel(after))
        assertEquals(file, workspace.checkedPdf(captured))
        assertArrayEquals(bytes, file.readBytes())
        assertThrows(ReportChangedSinceReviewException::class.java) { runBlocking {
            workspace.checkedPdf(captured.copy(summary = captured.summary.copy(shiftDate = after)))
        } }
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(file, workspace.checkedPdf(captured))
    }

}
