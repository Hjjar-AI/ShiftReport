package com.hos.rushdpatients.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.data.model.*
import com.hos.rushdpatients.domain.report.ReportSummary
import com.hos.rushdpatients.testutil.IsolatedStorageContext
import com.hos.rushdpatients.ui.theme.LightClinicalColors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PdfRenderingTest {
    private val context = IsolatedStorageContext()
    @After fun cleanup() = context.cleanUp()
    private fun patients() = (1..8).map { n -> Patient(id = "p-$n", name = "شاي تجريبي", sortOrder = n,
        initialDiagnosis = "تشخيص تجريبي", treatmentPlan = "خطة تجريبية", labs = "نتائج تجريبية",
        followUp = (1..12).joinToString("\n") { "متابعة عربية تجريبية للقراءة دون بيانات حقيقية" },
        tasks = listOf(PatientTask("t-$n", "فحص تجريبي"))) }
    private suspend fun export(cards: Boolean, options: PdfExportOptions, rows: List<Patient> = patients()): File {
        return PdfReportExporter(context).export(rows, emptyList(), ReportSummary(rows.size, rows.size, 0,
            LocalDate.of(2026, 1, 1), emptyList()), emptyMap(), emptyMap(), options, cards,
            File(context.cacheDir, "synthetic.pdf"), documentLabel = "DEMO — بيانات تجريبية")
    }
    private fun renderAll(
        file: File, landscape: Boolean, artifactName: String = if (landscape) "classic" else "a5",
        requiredFillColors: Set<Int> = emptySet()
    ): Int {
        val remainingFillColors = requiredFillColors.toMutableSet()
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertTrue(renderer.pageCount > 1)
            repeat(renderer.pageCount) { index -> renderer.openPage(index).use { page ->
                if (landscape) assertTrue(page.width > page.height) else assertTrue(page.height > page.width)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                assertTrue("Blank PDF page $index", pixels.count { Color.alpha(it) > 0 && (Color.red(it) < 220 || Color.green(it) < 220 || Color.blue(it) < 220) } > 100)
                remainingFillColors.removeAll { color -> color in pixels }
                val artifacts = File(context.getExternalFilesDir(null), "verification-artifacts/pdf").apply { mkdirs() }
                val style = artifactName
                File(artifacts, "$style-page-${index + 1}.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                file.copyTo(File(artifacts, "$style.pdf"), overwrite = true)
                bitmap.recycle()
            } }
            assertTrue("Missing clinical badge fill colors: $remainingFillColors", remainingFillColors.isEmpty())
            return renderer.pageCount
        }
    }
    @Test fun longArabicClassicReportPaginatesAndEveryPageRenders() = runBlocking<Unit> {
        renderAll(export(false, PdfExportOptions()), false, "classic")
    }
    @Test fun a5CardsIncludeIndexAndRenderEveryPatientPage() = runBlocking<Unit> {
        assertTrue(renderAll(export(true, PdfExportOptions(paperSize = PdfPaperSize.A5)), false) >= 9)
    }

    @Test fun a5TreatmentAlignsLatinAndNumericLinesLeftAndArabicLinesRight() = runBlocking<Unit> {
        val row = Patient(id = "therapy", name = "شاي", sortOrder = 1, initialDiagnosis = "تشخيص تجريبي",
            treatmentPlan = "Dose: 5 mg\n138 / 4.1\nجرعة 5 mg")
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5)
        val file = export(true, options, listOf(row))
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertEquals(2, renderer.pageCount)
            renderer.openPage(1).use { page ->
                val scale = 3
                val bitmap = Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888)
                try {
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val columnLeft = ((page.width / 2f + 4f) * scale).roundToInt()
                    val columnRight = ((page.width - 4f * 72f / 25.4f - 5f) * scale).roundToInt()
                    val bandColor = PdfPalette.resolve(options).teamSubheader
                    // Treatment is the last clinical band in this fixture. Sample away from the heading glyphs.
                    val bandBottom = (0 until bitmap.height / 2).last { y ->
                        bitmap.getPixel(columnLeft + 12 * scale, y) == bandColor
                    } + 1
                    val paint = Paint().apply { typeface = PdfFonts(context).regular; textSize = 14f }
                    val lineHeight = PdfTextWrapper.lineHeight(paint) * scale
                    val left = columnLeft + scale until columnLeft + 38 * scale
                    val right = columnRight - 38 * scale until columnRight - scale
                    fun hasDarkInk(xs: IntRange, line: Int): Boolean {
                        val top = bandBottom + (line * lineHeight).roundToInt()
                        val bottom = bandBottom + ((line + 1) * lineHeight).roundToInt()
                        return (top until bottom).any { y -> xs.any { x ->
                            val pixel = bitmap.getPixel(x, y)
                            maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 96
                        } }
                    }
                    for (line in 0..2) {
                        assertEquals("Left edge of treatment line ${line + 1}", line < 2, hasDarkInk(left, line))
                        assertEquals("Right edge of treatment line ${line + 1}", line == 2, hasDarkInk(right, line))
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun taskHeavyPatient() = Patient(id = "task-tea", name = "شاي تجريبي", sortOrder = 1,
        initialDiagnosis = "تشخيص تجريبي", labs = "Na=140 — نتيجة تجريبية 💊",
        treatmentPlan = "بداية الخطة\n" + "ملاحظة علاجية عربية للقراءة ".repeat(30) + "\nنهاية الخطة",
        tasks = (1..40).map { n -> PatientTask("task-$n", "فحص تجريبي $n — مراجعة نتيجة 12.5 mg 💊",
            done = n % 2 == 0, priority = if (n == 40) TaskPriority.HIGH else TaskPriority.NORMAL,
            completedByDoctorId = if (n % 2 == 0) "cedar" else null,
            completedByName = if (n % 2 == 0) "أرز" else null,
            completedAtEpochMillis = if (n % 2 == 0) 1000 else null) })

    @Test fun smallPaperClassicWithLongClinicalTextAndFortyTasksRendersEveryContinuation() = runBlocking<Unit> {
        val row = taskHeavyPatient()
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5, rowShading = PdfRowShading.NONE, ruleContrast = PdfRuleContrast.STRONG)
        val file = export(false, options, listOf(row))
        assertTrue(renderAll(file, false, "classic-a5-task-heavy") > 1)
    }

    @Test fun a5CardsRenderLightAndPreserveLongClinicalContinuationPages() = runBlocking<Unit> {
        val row = taskHeavyPatient().copy(
            labs = "Na: 140 — نتيجة تجريبية\n138 / 4.1\nالهيموغلوبين Hb: 12.5",
            badges = listOf(
                PatientBadge("تنبيه تجريبي", PatientBadgePriority.HIGH),
                PatientBadge("ملاحظة تجريبية", PatientBadgePriority.MEDIUM)
            )
        )
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5, ruleWeight = PdfRuleWeight.THICK, ruleContrast = PdfRuleContrast.STRONG)
        val file = export(true, options, listOf(row))
        val badgeFills = setOf(LightClinicalColors.urgentContainer.toArgb(), LightClinicalColors.warningContainer.toArgb())
        assertTrue(renderAll(file, false, "cards-task-heavy", requiredFillColors = badgeFills) > 2)
        val notes = PdfPatientContent.buildNotesCell(row)
        row.tasks.forEach { assertTrue(notes.contains(it.description)) }
        assertFalse(notes.contains("أرز"))
        assertTrue(notes.contains(row.labs))
    }
}
