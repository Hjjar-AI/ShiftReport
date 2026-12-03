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
    private suspend fun export(cards: Boolean, options: PdfExportOptions, rows: List<Patient> = patients(),
        reportDate: LocalDate = LocalDate.of(2026, 1, 1)): File {
        return PdfReportExporter(context).export(rows, emptyList(), ReportSummary(rows.size, rows.size, 0,
            reportDate, emptyList()), emptyMap(), emptyMap(), options, cards,
            File(context.cacheDir, "synthetic.pdf"), documentLabel = "DEMO — بيانات تجريبية")
    }
    private fun renderAll(
        file: File, landscape: Boolean, artifactName: String = if (landscape) "classic" else "a5",
        requiredFillColors: Set<Int> = emptySet(), minimumFillPages: Map<Int, Int> = emptyMap()
    ): Int {
        val remainingFillColors = requiredFillColors.toMutableSet()
        val fillPages = minimumFillPages.keys.associateWith { 0 }.toMutableMap()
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
                fillPages.keys.toList().forEach { color ->
                    if (color in pixels) {
                        fillPages[color] = fillPages.getValue(color) + 1
                        assertTrue("Continued badge page lost its section heading",
                            PdfPalette.resolve(PdfExportOptions()).teamSubheader in pixels)
                    }
                }
                val artifacts = File(context.getExternalFilesDir(null), "verification-artifacts/pdf").apply { mkdirs() }
                val style = artifactName
                File(artifacts, "$style-page-${index + 1}.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                file.copyTo(File(artifacts, "$style.pdf"), overwrite = true)
                bitmap.recycle()
            } }
            assertTrue("Missing clinical badge fill colors: $remainingFillColors", remainingFillColors.isEmpty())
            minimumFillPages.forEach { (color, count) ->
                assertTrue("Badge did not exercise page continuation", fillPages.getValue(color) >= count)
            }
            return renderer.pageCount
        }
    }
    private fun patientPage(file: File, inspect: (Bitmap, Int) -> Unit) {
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertEquals(2, renderer.pageCount)
            renderer.openPage(1).use { page ->
                val scale = 3
                val bitmap = Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    inspect(bitmap, scale)
                } finally { bitmap.recycle() }
            }
        }
    }
    private fun colorBands(bitmap: Bitmap, x: Int, color: Int, from: Int = 0, to: Int = bitmap.height): List<IntRange> {
        val bands = mutableListOf<IntRange>()
        var start: Int? = null
        for (y in from until to) {
            if (bitmap.getPixel(x, y) == color) {
                if (start == null) start = y
            } else if (start != null) {
                if (y - start >= 3) bands += start until y
                start = null
            }
        }
        start?.let { if (to - it >= 3) bands += it until to }
        return bands
    }
    private fun darkInk(bitmap: Bitmap, xs: IntRange, ys: IntRange): Boolean = ys.any { y -> xs.any { x ->
        val pixel = bitmap.getPixel(x, y)
        maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 96
    } }
    @Test fun longArabicClassicReportPaginatesAndEveryPageRenders() = runBlocking<Unit> {
        renderAll(export(false, PdfExportOptions()), false, "classic")
    }
    @Test fun a5CardsIncludeIndexAndRenderEveryPatientPage() = runBlocking<Unit> {
        val indexFile = export(true, PdfExportOptions(paperSize = PdfPaperSize.A5))
        assertTrue(renderAll(indexFile, false) >= 9)
        PdfRenderer(ParcelFileDescriptor.open(indexFile, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            renderer.openPage(0).use { page ->
                val scale = 3
                val bitmap = Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val left = (4f * 72f / 25.4f + 5f) * scale
                    val columnWidth = ((page.width - 2 * (4f * 72f / 25.4f + 5f) - 4f) / 3f) * scale
                    val top = (12f * 72f / 25.4f * scale).roundToInt()
                    val bottom = ((10f + 12f) * 72f / 25.4f * scale).roundToInt() - 3
                    fun headerInk(xs: IntRange) = (top until bottom).any { y -> xs.any { x ->
                        val pixel = bitmap.getPixel(x, y)
                        minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 180
                    } }
                    assertTrue("Date digits must remain in their left header slot",
                        headerInk(left.roundToInt() until (left + columnWidth * .2f).roundToInt()))
                    assertTrue("Arabic shift heading must appear beside the date in the same slot",
                        headerInk((left + columnWidth * .8f).roundToInt() until (left + columnWidth).roundToInt()))
                } finally { bitmap.recycle() }
            }
        }
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5)
        val base = Patient(id = "badges", name = "شاي", sortOrder = 1,
            initialDiagnosis = "تشخيص تجريبي", treatmentPlan = "خطة تجريبية")
        var introductionBottom: Int? = null
        for (priority in listOf(false, true)) for (badgesPresent in listOf(false, true)) {
            val badges = if (badgesPresent) listOf(
                PatientBadge("شارة حمراء", PatientBadgePriority.HIGH),
                PatientBadge("شارة صفراء", PatientBadgePriority.MEDIUM),
                PatientBadge("شارة عادية"), PatientBadge("شارة منخفضة", PatientBadgePriority.LOW),
                PatientBadge(" ", PatientBadgePriority.HIGH)) else listOf(PatientBadge(" "))
            val file = export(true, options, listOf(base.copy(isPriority = priority, badges = badges)))
            patientPage(file) { bitmap, scale ->
                val columnLeft = bitmap.width / 2 + 4 * scale
                val columnRight = ((bitmap.width.toFloat() / scale - 4f * 72f / 25.4f - 5f) * scale).roundToInt()
                val palette = PdfPalette.resolve(options)
                val bands = colorBands(bitmap, columnLeft + 4 * scale, palette.teamSubheader)
                val hasSection = priority || badgesPresent
                assertEquals("Optional badge section count", if (hasSection) 3 else 2, bands.size)
                introductionBottom?.let { assertEquals("Priority must not add another demographics line", it, bands.first().first) }
                introductionBottom = bands.first().first
                if (hasSection) {
                    val from = bands[1].last + 1
                    val to = bands[2].first
                    val sampleX = columnRight - 2 * scale
                    val neutral = colorBands(bitmap, sampleX, palette.summary, from, to)
                    assertEquals("Priority/neutral/low badges must occur exactly once",
                        (if (priority) 1 else 0) + (if (badgesPresent) 2 else 0), neutral.size)
                    for (color in listOf(LightClinicalColors.urgentContainer.toArgb(), LightClinicalColors.warningContainer.toArgb())) {
                        assertEquals("Colored badges must follow diagnosis and precede treatment",
                            if (badgesPresent) 1 else 0, colorBands(bitmap, sampleX, color, from, to).size)
                        assertTrue(colorBands(bitmap, sampleX, color, 0, bands[1].first).isEmpty())
                    }
                    assertTrue("Badge section lost its text", darkInk(bitmap,
                        columnLeft until columnRight, from until to))
                }
            }
        }
    }

    @Test fun a5TreatmentAlignsLatinAndNumericLinesLeftAndArabicLinesRight() = runBlocking<Unit> {
        val text = "Dose: 5 mg\n138 / 4.1\nجرعة 5 mg\nA ثم\nنص A\n(12) A\n(12) نص"
        val expectedLeft = listOf(true, true, false, true, false, true, false)
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5)
        for (labs in listOf(false, true)) {
            val row = Patient(id = "therapy", name = "شاي", sortOrder = 1, initialDiagnosis = "تشخيص تجريبي",
                treatmentPlan = if (labs) "" else text, labs = if (labs) text else "")
            patientPage(export(true, options, listOf(row))) { bitmap, scale ->
                val columnLeft = bitmap.width / 2 + 4 * scale
                val columnRight = ((bitmap.width.toFloat() / scale - 4f * 72f / 25.4f - 5f) * scale).roundToInt()
                val bands = colorBands(bitmap, columnLeft + 4 * scale, PdfPalette.resolve(options).teamSubheader)
                assertEquals(2, bands.size)
                val bandBottom = bands.last().last + 1
                val paint = Paint().apply { typeface = PdfFonts(context).regular; textSize = 14f }
                val lineHeight = PdfTextWrapper.lineHeight(paint) * scale
                for ((line, left) in expectedLeft.withIndex()) {
                    val ys = bandBottom + (line * lineHeight).roundToInt() until
                        bandBottom + ((line + 1) * lineHeight).roundToInt()
                    assertEquals("Left edge: labs=$labs line=$line", left,
                        darkInk(bitmap, columnLeft + scale until columnLeft + 38 * scale, ys))
                    assertEquals("Right edge: labs=$labs line=$line", !left,
                        darkInk(bitmap, columnRight - 38 * scale until columnRight - scale, ys))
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
            otherNotes = "ملاحظة أخرى أولى\nملاحظة أخرى ثانية",
            badges = listOf(
                PatientBadge("تنبيه طويل للمراجعة ".repeat(120), PatientBadgePriority.HIGH),
                PatientBadge("ملاحظة تجريبية", PatientBadgePriority.MEDIUM)
            )
        )
        val options = PdfExportOptions(paperSize = PdfPaperSize.A5, ruleWeight = PdfRuleWeight.THICK, ruleContrast = PdfRuleContrast.STRONG)
        val file = export(true, options, listOf(row))
        val badgeFills = setOf(LightClinicalColors.urgentContainer.toArgb(), LightClinicalColors.warningContainer.toArgb())
        assertTrue(renderAll(file, false, "cards-task-heavy", requiredFillColors = badgeFills,
            minimumFillPages = mapOf(LightClinicalColors.urgentContainer.toArgb() to 2)) > 2)
        val notes = PdfPatientContent.buildNotesCell(row)
        row.tasks.forEach { assertTrue(notes.contains(it.description)) }
        assertFalse(notes.contains("أرز"))
        assertTrue(notes.contains(row.labs))
        assertTrue(notes.contains(row.otherNotes))
    }
    @Test fun arabicWeekdayHeadersFitEveryDayInTheExistingIndexDateSlot() = runBlocking<Unit> {
        val row = Patient(id = "weekday", name = "شاي", sortOrder = 1, initialDiagnosis = "تشخيص تجريبي")
        var firstFrameTop: Int? = null
        for (day in 0L..6L) {
            val file = export(true, PdfExportOptions(paperSize = PdfPaperSize.A5), listOf(row),
                reportDate = LocalDate.of(2026, 11, 29).plusDays(day))
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                renderer.openPage(0).use { page ->
                    val scale = 3
                    val bitmap = Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val margin = 4f * 72f / 25.4f
                        val left = (margin + 5f) * scale
                        val width = (page.width - 2 * (margin + 5f) - 4f) / 3f * scale
                        val top = (12f * 72f / 25.4f * scale).roundToInt()
                        val frameTop = (22f * 72f / 25.4f * scale).roundToInt()
                        var minimumInk = Int.MAX_VALUE
                        var maximumInk = Int.MIN_VALUE
                        val dateInkRows = mutableSetOf<Int>()
                        for (y in top until frameTop - 3) {
                            for (x in left.roundToInt() - 3 until (left + width).roundToInt() + 6) {
                                val pixel = bitmap.getPixel(x, y)
                                if (minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 180) {
                                    minimumInk = minOf(minimumInk, x)
                                    maximumInk = maxOf(maximumInk, x)
                                    dateInkRows += y
                                }
                            }
                        }
                        assertTrue("Missing date/header text for weekday $day", minimumInk < maximumInk)
                        assertTrue("Date moved out of its left slot", minimumInk >= left.roundToInt() - 1)
                        assertTrue("Weekday overlaps totals", maximumInk <= (left + width).roundToInt() + 1)
                        assertTrue("Numeric date disappeared", minimumInk < left + width * .2f)
                        assertTrue("Arabic weekday disappeared", maximumInk > left + width * .5f)
                        val totalsLeft = (left + width + 4f * scale).roundToInt()
                        val totalsRight = (page.width * scale - left).roundToInt()
                        val totalsInkRows = (top until frameTop - 3).filter { y ->
                            (totalsLeft until totalsRight).any { x ->
                                val pixel = bitmap.getPixel(x, y)
                                minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 180
                            }
                        }
                        assertTrue("Missing right-hand totals", totalsInkRows.isNotEmpty())
                        assertTrue("Date and totals must occupy the same header row", totalsInkRows.any(dateInkRows::contains))
                        val borderX = (margin * scale).roundToInt()
                        val framePixels = (top until (100 * scale)).filter { y ->
                            (borderX - 2..borderX + 2).any { x ->
                                val pixel = bitmap.getPixel(x, y)
                                Color.red(pixel) in 200..254 && Color.blue(pixel) > Color.red(pixel) && Color.blue(pixel) < 255
                            }
                        }
                        assertTrue("Index frame disappeared", framePixels.isNotEmpty())
                        val actualTop = framePixels.first()
                        assertTrue("Index frame moved vertically", actualTop in frameTop - 2..frameTop + 6 * scale)
                        firstFrameTop?.let { assertEquals("Weekday length must not move the index frame", it, actualTop) }
                        firstFrameTop = actualTop
                    } finally { bitmap.recycle() }
                }
            }
        }
    }

}
