package com.hos.rushdpatients.ui.demo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.*
import com.hos.rushdpatients.domain.doctor.DoctorEditInput
import com.hos.rushdpatients.domain.doctor.DoctorTeams
import com.hos.rushdpatients.domain.report.*
import com.hos.rushdpatients.pdf.*
import com.hos.rushdpatients.testutil.IsolatedPdfContext
import com.hos.rushdpatients.ui.components.UiStrings
import com.hos.rushdpatients.ui.report.ReportStepOutcome
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

/** Real demo adapters/renderers with isolated dummy data; no production repositories or transport. */
@RunWith(AndroidJUnit4::class)
class DemoWorkflowDeviceTest {
    private lateinit var context: IsolatedPdfContext
    private lateinit var vm: DemoWardViewModel
    private lateinit var repository: InMemoryDemoWardRepository
    private val store = ViewModelStore()
    private fun main(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    @Before fun open() {
        context = IsolatedPdfContext()
        main {
            repository = InMemoryDemoWardRepository()
            vm = DemoWardViewModel(UiStrings(context), context, repository,
                PdfReportExporter(context), PdfAssignmentRenderer(context), MediaStoreSaver(), TextReportBuilder())
            store.put("demo", vm)
        }
    }
    @After fun close() { main { store.clear() }; context.cleanUp() }
    private suspend fun idle() = withTimeout(30000) { while (vm.report.state.value.isBusy) delay(20) }
    private suspend fun preview(route: String = "general", draft: Boolean = true): android.net.Uri {
        main { vm.report.previewExportPdf(route, draft) }; idle()
        assertNull(vm.report.state.value.error)
        return requireNotNull(vm.report.state.value.pdfPreviewUri)
    }
    private fun bytes(uri: android.net.Uri) = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }

    @Test fun clinicalFetchUndoResetNeverWriteSettingsOrSessionFiles() {
        val prefs = context.getSharedPreferences("sentinel", Context.MODE_PRIVATE)
        prefs.edit().putString("keep", "unchanged").commit()
        val sentinel = File(context.filesDir, "sentinel").apply { writeText("unchanged") }
        val before = vm.state.value.patients.first()
        main {
            assertTrue(vm.save(before.copy(labs = "نتيجة محلية تجريبية", labGroups = emptyList())))
            vm.controller.bringLatestData()
        }
        assertFalse(vm.state.value.fetchChoiceRequired)
        assertTrue(vm.canUndoFetch)
        assertEquals(before.labs, vm.state.value.patients.single { it.id == before.id }.labs)
        main { vm.undoFetch() }
        assertEquals("نتيجة محلية تجريبية", vm.state.value.patients.single { it.id == before.id }.labs)
        main { vm.reset() }
        assertEquals(before.labs, vm.state.value.patients.single { it.id == before.id }.labs)
        assertEquals(mapOf("keep" to "unchanged"), prefs.all)
        assertEquals(listOf(sentinel.name), context.filesDir.listFiles().orEmpty().map { it.name })
        assertEquals("unchanged", sentinel.readText())
        assertTrue(context.getDatabasePath("probe").parentFile!!.listFiles().orEmpty().isEmpty())
    }

    @Test fun doctorEntryDiscardsPinTelegramAndCustomTitleWhileRetainingClinicalRole() {
        main { vm.doctors.addDoctor(DoctorEditInput("دردار", "شجرة", Gender.MALE,
            ClinicalRole.RESIDENT, "2468", "legacy title", 456, shortName = "دردار"), {}) }
        val doctor = vm.state.value.doctors.single { it.firstName == "دردار" }
        assertNull(doctor.telegramId)
        assertNull(doctor.customTitle)
        assertTrue(doctor.extraOptions.none { it.startsWith("pin:") })
        assertEquals(ClinicalRole.RESIDENT, doctor.clinicalRole)
        assertEquals("دردار", doctor.shortName)
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun generalAndSupervisorPreviewShareExactBytesAndRejectLaterClinicalChanges() = runBlocking<Unit> {
        main { vm.report.load() }
        val general = preview()
        val reviewed = bytes(general)
        main { vm.report.onPdfPreviewOpened(general); vm.report.shareExportPdf("general", true) }; idle()
        assertArrayEquals(reviewed, bytes(requireNotNull(vm.report.state.value.pdfShareUri)))
        main { vm.report.consumePdfShare() }
        verifyExplicitLocalCopy(reviewed, save = { vm.report.saveExportPdfs(setOf("general"), true) },
            waitUntilIdle = ::idle, currentError = { vm.report.state.value.error })
        val supervisor = vm.report.state.value.supervisorTargets.first().doctorId
        val route = "supervisor:$supervisor"
        val target = preview(route)
        val targetBytes = bytes(target)
        main { vm.report.onPdfPreviewOpened(target); vm.report.shareExportPdf(route, true) }; idle()
        assertArrayEquals(targetBytes, bytes(requireNotNull(vm.report.state.value.pdfShareUri)))
        main {
            vm.report.consumePdfShare()
            val patient = vm.state.value.patients.first()
            vm.save(patient.copy(labs = "تعديل بعد المعاينة"))
            vm.report.shareExportPdf("general", true)
        }
        idle()
        assertNotNull(vm.report.state.value.error)
        assertNull(vm.report.state.value.pdfShareUri)
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
    }

    @Test fun simulatedSelectedDeliveryCreatesOnlyMemoryReceiptsAndResetDiscardsThem() = runBlocking<Unit> {
        main { vm.report.load(); vm.report.setReportAsPdf(false) }
        val supervisor = vm.report.state.value.supervisorTargets.first().doctorId
        val target = preview("supervisor:$supervisor", false)
        main {
            vm.report.onPdfPreviewOpened(target)
            vm.report.sendSelectedReports(true, setOf(supervisor), false)
        }
        idle()
        assertEquals(ReportStepOutcome.CONFIRMED, vm.report.state.value.deliveryOutcome)
        assertEquals(2, vm.report.state.value.deliveryRecords.size)
        assertTrue(vm.report.state.value.deliveryRecords.all { it.status == DeliveryStatus.SENT && it.label.startsWith("DEMO") })
        main { vm.reset(); vm.report.load() }
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun demoClassicCardsAndEmptyRosterAssignmentsProduceRenderableMarkedArtifacts() = runBlocking<Unit> {
        val artifacts = File(context.getExternalFilesDir(null), "verification-artifacts/demo-coverage").apply { mkdirs() }
        main {
            val patient = vm.state.value.patients.first()
            vm.save(patient.copy(treatmentPlan = "BEGIN_TREATMENT\n" +
                (1..36).joinToString("\n") { "MED_%02d — خطة علاجية تجريبية 12.5 mg".format(it) } + "\nEND_TREATMENT",
                tasks = (1..40).map { PatientTask("task-$it", "TASK_%02d — متابعة تجريبية".format(it), done = it % 2 == 0) },
                labs = "END_LABS Na=140"))
        }
        for (style in PdfStyle.entries) for (paper in listOf(PdfPaperSize.A4, PdfPaperSize.A5)) {
            main { vm.report.load(); vm.report.setPdfAppearance(style, PdfExportOptions(paperSize = paper)) }
            val uri = preview()
            val file = File(artifacts, "DEMO-${style.name}-${paper.name}.pdf").apply { writeBytes(bytes(uri)) }
            renderEveryPage(file)
        }
        main {
            val patient = vm.state.value.patients.first()
            val supervisor = vm.state.value.doctors.first { it.clinicalRole == ClinicalRole.SUPERVISOR && it.id != patient.responsibleSpecialistId }
            vm.save(patient.copy(responsibleSpecialistId = supervisor.id))
            assertEquals(com.hos.rushdpatients.util.ShiftDate.current(), vm.state.value.patients.single { it.id == patient.id }.assignmentChangedOn)
            repository.state.value = repository.state.value.copy(shiftDoctorIds = emptyList())
            vm.report.load()
        }
        val uri = preview("assignments", false)
        val file = File(artifacts, "DEMO-assignments-empty-roster.pdf").apply { writeBytes(bytes(uri)) }
        renderEveryPage(file, expectHighlight = true)
        assertNull(vm.report.state.value.summary)

        val leadingSupervisor = requireNotNull(vm.state.value.ordered.first().responsibleSpecialistId)
        val resident = vm.state.value.doctors.first { it.teamSupervisorId == leadingSupervisor }
        assertEquals(resident.fullName, resident.assignmentRosterName)
        main {
            val current = repository.state.value
            repository.state.value = current.copy(doctors = current.doctors.map {
                if (it.id == resident.id) it.copy(extraOptions = it.options.withShortName("دردار")) else it
            })
            vm.report.load()
        }
        val renamedUri = preview("assignments", false)
        val renamed = File.createTempFile("assignment-short-name-", ".pdf", context.cacheDir)
        try {
            renamed.writeBytes(bytes(renamedUri))
            val rosterFill = PdfPalette.resolve(vm.report.state.value.pdfOptions).teamSubheader
            assertFalse("The rendered roster still displays the fallback name",
                firstAssignmentRoster(file, rosterFill).contentEquals(firstAssignmentRoster(renamed, rosterFill)))
        } finally {
            renamed.delete()
        }
        verifyResidentAssignmentsExport(artifacts)
    }

    private suspend fun verifyResidentAssignmentsExport(artifacts: File) {
        val ward = repository.state.value
        val supervisors = ward.doctors.filter { it.clinicalRole == ClinicalRole.SUPERVISOR }.take(2)
        assertEquals(2, supervisors.size)
        val sample = ward.doctors.first { it.clinicalRole == ClinicalRole.RESIDENT }
        val first = DoctorTeams.assign(sample.copy(id = "resident-first", fullName = "د. أرز شجرة",
            extraOptions = sample.options.withShortName("أرز")), supervisors[0].id)
        val second = DoctorTeams.assign(sample.copy(id = "resident-second", fullName = "د. بلوط شجرة"), supervisors[1].id)
        val unassigned = DoctorTeams.assign(sample.copy(id = "resident-unassigned", fullName = "د. سرو شجرة"), null)
        main {
            repository.state.value = ward.copy(doctors = supervisors + listOf(first, second, unassigned),
                patients = emptyList(), shiftDoctorIds = emptyList(), actorId = first.id)
        }
        val export = vm.residentAssignmentsExport
        suspend fun awaitExport() = withTimeout(30000) { while (export.state.value.busy) delay(20) }
        main { export.preview() }
        awaitExport()
        assertNull(export.state.value.error)
        val preview = requireNotNull(export.state.value.previewUri)
        assertFalse(export.state.value.reviewed)
        val reviewed = bytes(preview)
        val file = File(artifacts, "DEMO-resident-assignments.pdf").apply { writeBytes(reviewed) }
        renderEveryPage(file)
        val accent = requireNotNull(vm.demoAppearance.value).accent
        assertResidentColumns(file, PdfPalette.resolve(PdfExportOptions(appTheme = accent)))
        main { export.previewOpened(preview) }
        assertTrue(export.state.value.reviewed)
        val filenamePattern = "توزيع الأطباء المقيمين %_DEMO.pdf"
        verifyExplicitLocalCopy(reviewed, save = export::save, waitUntilIdle = ::awaitExport,
            currentError = { export.state.value.error }, filenamePattern = filenamePattern)

        main {
            repository.state.value = repository.state.value.copy(doctors = supervisors +
                listOf(DoctorTeams.assign(first, supervisors[1].id), second, unassigned))
        }
        verifyExplicitLocalCopy(null, save = export::save, waitUntilIdle = ::awaitExport,
            currentError = { export.state.value.error }, filenamePattern = filenamePattern)
        assertEquals(context.getString(R.string.ui_report_pdf_workspace_003), export.state.value.error)
        assertFalse(export.state.value.reviewed)
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
    }

    private fun assertResidentColumns(file: File, palette: PdfPalette.Resolved) {
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            assertEquals(1, pdf.pageCount)
            pdf.openPage(0).use { page ->
                assertEquals(PdfPaperSize.A5.widthPoints, page.width)
                assertEquals(PdfPaperSize.A5.heightPoints, page.height)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val columnSamples = listOf(page.width / 4, page.width * 3 / 4)
                    val blankPositions = listOf(page.width / 10, page.width / 2, page.width * 9 / 10)
                    val headerBottom = (40..100).lastOrNull { y ->
                        columnSamples.all { x -> bitmap.getPixel(x, y) == palette.titleHeader } &&
                            blankPositions.all { x -> bitmap.getPixel(x, y) == Color.WHITE }
                    }
                    assertNotNull("Expected two centered supervisor columns with a gutter", headerBottom)
                    val bottom = requireNotNull(headerBottom)
                    val nameRows = (bottom + 1)..(bottom + 32)
                    for (sample in columnSamples) {
                        assertTrue("Each column must have a resident name beneath its heading", nameRows.any { y ->
                            (sample - 45..sample + 45).any { x -> bitmap.getPixel(x, y) == palette.text }
                        })
                    }
                    assertTrue("Unassigned residents must leave the outer table area empty", nameRows.all { y ->
                        (10 until page.width / 6).all { x -> bitmap.getPixel(x, y) == Color.WHITE } &&
                            (page.width * 5 / 6 until page.width - 10).all { x -> bitmap.getPixel(x, y) == Color.WHITE }
                    })

                    val bidi = BidiFormatter.getInstance()
                    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = PdfFonts(context).regular
                        textSize = 6.5f
                    }
                    fun assertFooterLine(label: String, text: String, paint: Paint, rows: IntRange) {
                        val columns = (0 until page.width).filter { x ->
                            rows.any { y ->
                                val pixel = bitmap.getPixel(x, y)
                                maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 192
                            }
                        }
                        assertTrue("Missing $label", columns.isNotEmpty())
                        val measuredWidth = paint.measureText(bidi.unicodeWrap(text, TextDirectionHeuristics.FIRSTSTRONG_LTR))
                        assertEquals("$label width", measuredWidth, (columns.last() - columns.first() + 1).toFloat(), 5f)
                    }
                    val metadataTop = (page.height - 6 + footerPaint.fontMetrics.top).roundToInt()
                    val credit = context.getString(R.string.pdf_assignment_supervision_credit)
                    val creditPaint = Paint(footerPaint).apply { textSize = 15f }
                    assertFooterLine("15 pt supervision credit", credit, creditPaint, (metadataTop - 25) until metadataTop)
                    val demoLabel = context.getString(R.string.demo_document_label)
                    assertFooterLine("DEMO label and page number", "$demoLabel • 1", footerPaint, metadataTop until page.height)
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun firstAssignmentRoster(file: File, rosterFill: Int): IntArray =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val rosterRows = (0 until page.height).filter { y ->
                        (0 until page.width).count { x -> bitmap.getPixel(x, y) == rosterFill } >= page.width / 10
                    }
                    assertTrue("The patient assignment has no visible resident rows", rosterRows.isNotEmpty())
                    IntArray(page.width * rosterRows.size) { i ->
                        bitmap.getPixel(i % page.width, rosterRows[i / page.width])
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }

    private suspend fun verifyExplicitLocalCopy(
        expected: ByteArray?, save: () -> Unit, waitUntilIdle: suspend () -> Unit, currentError: () -> String?,
        filenamePattern: String = "%DEMO%"
    ) {
        fun assertOutcome() {
            if (expected == null) assertNotNull(currentError()) else assertNull(currentError())
        }
        val expectedCopies = if (expected == null) 0 else 1
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
            fun ownedDemoIds(): Set<Long> = context.contentResolver.query(collection,
                arrayOf(android.provider.MediaStore.MediaColumns._ID),
                "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(filenamePattern, "Download/RushdPatients/"), null)!!.use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) }
            }
            val before = ownedDemoIds()
            var created = emptySet<Long>()
            try {
                main(save); waitUntilIdle()
                assertOutcome()
                created = ownedDemoIds() - before
                assertEquals("Unexpected number of explicit demo copies", expectedCopies, created.size)
                if (expected != null) {
                    val uri = android.content.ContentUris.withAppendedId(collection, created.single())
                    assertArrayEquals(expected, bytes(uri))
                }
            } finally {
                // Compare IDs again so even a failed assertion removes only this operation's new files.
                (created + (ownedDemoIds() - before)).forEach { id ->
                    context.contentResolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null)
                }
            }
        } else {
            val directory = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS), "RushdPatients")
            val before = directory.listFiles().orEmpty().toSet()
            try {
                main(save); waitUntilIdle()
                assertOutcome()
                val created = directory.listFiles().orEmpty().toSet() - before
                assertEquals(expectedCopies, created.size)
                if (expected != null) assertArrayEquals(expected, created.single().readBytes())
            } finally { (directory.listFiles().orEmpty().toSet() - before).forEach { it.delete() } }
        }
    }

    private fun renderEveryPage(file: File, expectHighlight: Boolean = false) {
        var highlightedPixels = 0
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            assertTrue(pdf.pageCount > 0)
            repeat(pdf.pageCount) { index -> pdf.openPage(index).use { page ->
                assertTrue(page.height > page.width)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                highlightedPixels += pixels.count { Color.red(it) > 240 && Color.green(it) in 220..250 && Color.blue(it) in 140..210 }
                assertTrue("Blank demo page $index", pixels.count { Color.red(it) < 200 && Color.green(it) < 200 && Color.blue(it) < 200 } > 100)
                if (index == 0 || index == pdf.pageCount - 1) {
                    File(file.parentFile, "${file.nameWithoutExtension}-page-${index + 1}.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                bitmap.recycle()
            } }
        }
        if (expectHighlight) assertTrue("Changed assignment must have a visible pale-yellow name cell", highlightedPixels > 10)
    }
}
