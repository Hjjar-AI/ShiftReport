package com.hos.rushdpatients.pdf

import android.graphics.Color
import android.graphics.Paint
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import android.graphics.pdf.PdfDocument
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import com.hos.rushdpatients.R
import com.hos.rushdpatients.domain.patient.PatientAssignmentChange
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.ClinicalRole
import com.hos.rushdpatients.domain.doctor.DoctorTeams
import com.hos.rushdpatients.domain.doctor.ResidentRosterGroup
import com.hos.rushdpatients.domain.report.ReportSummary
import com.hos.rushdpatients.util.ShiftDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import kotlin.coroutines.coroutineContext
import javax.inject.Inject

/** Shared pure A5 renderer: right-to-left team placement and right-side Arabic numbering. */
class PdfAssignmentRenderer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private data class Name(val text: String, val number: Int? = null, val highlighted: Boolean = false)
    private data class Group(val supervisor: String, val members: List<Name>, val residentSummary: String? = null)
    private data class Row(
        val lines: List<String>, val height: Float, val number: Int? = null, val highlighted: Boolean = false,
        val fittedTextSize: Float? = null
    )
    private data class Team(val supervisor: Row, val residentSummary: Row?, val members: List<Row>) {
        val height: Float get() = supervisor.height + (residentSummary?.height ?: 0f) + members.sumOf { it.height.toDouble() }.toFloat()
    }

    suspend fun export(
        patients: List<Patient>, doctorNames: Map<String, String>, registry: List<Doctor>, summary: ReportSummary,
        options: PdfExportOptions, outputFile: File, documentLabel: String? = null
    ): File = withContext(Dispatchers.IO) {
        DoctorTeams.validate(registry)
        require(patients.isNotEmpty()) { "لا يوجد مرضى لتصدير توزيعهم" }
        var number = 1
        val groups = patients.groupBy { it.responsibleSpecialistId }.map { (supervisorId, members) ->
            coroutineContext.ensureActive()
            val supervisor = supervisorId?.let { doctorNames[it] ?: "مشرف محفوظ" } ?: "بدون مشرف"
            val residents = registry.filter { !it.isDeleted && it.clinicalRole == ClinicalRole.RESIDENT &&
                    supervisorId != null && it.teamSupervisorId == supervisorId }
                .joinToString("، ") { it.assignmentRosterName }.ifBlank { "لم يُحدد مقيم في الفريق" }
            Group(supervisor, members.map { patient ->
                Name(patient.displayName, number++, PatientAssignmentChange.highlighted(patient, summary.shiftDate))
            }, residents)
        }
        render(groups, "توزيع المرضى حسب المشرف", summary.shiftDate, options, outputFile, documentLabel,
            patientAssignments = true, legendText = context.getString(R.string.pdf_assignment_highlight_legend))
    }

    internal suspend fun exportResidentRoster(
        roster: List<ResidentRosterGroup>, options: PdfExportOptions, outputFile: File, documentLabel: String?,
        reportDate: LocalDate = ShiftDate.current()
    ): File = withContext(Dispatchers.IO) {
        require(roster.isNotEmpty()) { context.getString(R.string.resident_assignments_export_empty) }
        val groups = roster.map { team ->
            Group(team.supervisorName, team.residentNames.map { Name(it) })
        }
        render(groups, context.getString(R.string.resident_assignments_pdf_title), reportDate,
            options, outputFile, documentLabel, patientAssignments = false)
    }

    private suspend fun render(
        groups: List<Group>, title: String, reportDate: LocalDate, options: PdfExportOptions,
        outputFile: File, documentLabel: String?, patientAssignments: Boolean, legendText: String? = null
    ): File {
        val width = PdfPaperSize.A5.widthPoints
        val height = PdfPaperSize.A5.heightPoints
        val columnsPerRow = 3
        val margin = 10f
        val contentWidth = width - 2 * margin
        val columnGap = 3f
        val tableWidth = (contentWidth - (columnsPerRow - 1) * columnGap) / columnsPerRow
        val top = 8f
        val gap = 6f
        val headerGap = 2f
        val padding = 2f
        val numberWidth = 16f
        val palette = PdfPalette.resolve(options)
        val fonts = PdfFonts(context)
        val bidi = BidiFormatter.getInstance()
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fonts.regular; textSize = 10f; textAlign = Paint.Align.RIGHT; color = palette.text }
        val namePaint = Paint(body).apply {
            textSize = if (patientAssignments) 12f else 11f
            typeface = fonts.bold
        }
        val numberPaint = Paint(namePaint).apply { textSize = 11f; textAlign = Paint.Align.CENTER }
        val residentPaint = Paint(namePaint).apply { textSize = 10.5f }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = palette.ruleWidth; color = palette.ruleColor }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fun row(
            text: String, paint: Paint, availableWidth: Float, number: Int? = null,
            highlighted: Boolean = false, fitOneLine: Boolean = false
        ): Row {
            val textWidth = availableWidth - 2 * padding
            if (fitOneLine) {
                val line = text.lineSequence().joinToString(" ").trim()
                val directed = bidi.unicodeWrap(line, TextDirectionHeuristics.FIRSTSTRONG_LTR)
                val fitted = PdfTextFitter.singleLine(directed, paint, textWidth)
                return Row(listOf(line), PdfTextWrapper.lineHeight(paint) + 2 * padding, number, highlighted, fitted.textSize)
            }
            val lines = PdfTextWrapper.wrap(text, paint, textWidth)
            return Row(lines, lines.size * PdfTextWrapper.lineHeight(paint) + 2 * padding, number, highlighted)
        }
        val titleText = bidi.unicodeWrap(title, TextDirectionHeuristics.FIRSTSTRONG_LTR)
        val dateText = "\u200F" + BidiFormatter.getInstance(true).unicodeWrap(
            ShiftDate.arabicLabel(reportDate, includeShiftPrefix = false), TextDirectionHeuristics.FIRSTSTRONG_RTL
        )
        val headerTextGap = 6f
        val dateSizeDifference = 1f
        val headerPaint = Paint(namePaint).apply {
            textSize = 15f
            textAlign = Paint.Align.RIGHT
            color = palette.titleHeader
        }
        val datePaint = Paint(headerPaint).apply { textAlign = Paint.Align.LEFT }
        val titlePaint = PdfTextFitter.fit(headerPaint, minimumSize = 2f) { paint ->
            datePaint.textSize = paint.textSize - dateSizeDifference
            paint.measureText(titleText) + datePaint.measureText(dateText) + headerTextGap <= contentWidth
        }
        datePaint.textSize = titlePaint.textSize - dateSizeDifference
        val headerBaseline = top + padding - titlePaint.fontMetrics.top
        val legendTop = top + PdfTextWrapper.lineHeight(titlePaint) + 2 * padding
        val legendPaint = Paint(namePaint).apply { textSize = 11f; color = Color.BLACK }
        val legend = legendText?.let { row(it, legendPaint, contentWidth) }
        val footer = Paint(body).apply { textSize = 6.5f; textAlign = Paint.Align.CENTER }
        val footerCreditPaint = Paint(footer).apply { textSize = titlePaint.textSize }
        val footerCredit = context.getString(R.string.pdf_assignment_supervision_credit)
        val footerGap = 2f
        val footerBaseline = height - 6f
        val creditBaseline = footerBaseline + footer.fontMetrics.top - footerGap - footerCreditPaint.fontMetrics.bottom
        val tableBottom = creditBaseline + footerCreditPaint.fontMetrics.top - footerGap
        val tableTop = legendTop + (legend?.height ?: 0f) + headerGap
        val maxTableHeight = tableBottom - tableTop
        val fragments = mutableListOf<Team>()
        groups.forEach { group ->
            coroutineContext.ensureActive()
            val supervisor = row(group.supervisor, namePaint, tableWidth, fitOneLine = patientAssignments)
            val residentRow = group.residentSummary?.let { row(it, residentPaint, tableWidth) }
            val headingHeight = supervisor.height + (residentRow?.height ?: 0f)
            require(headingHeight <= maxTableHeight) { "أسماء الفريق أطول من مساحة جدول A5" }
            var rows = mutableListOf<Row>()
            var used = headingHeight
            group.members.forEach { member ->
                val memberWidth = if (member.number == null) tableWidth else tableWidth - numberWidth
                val memberRow = row(member.text, namePaint, memberWidth, member.number, member.highlighted,
                    fitOneLine = patientAssignments)
                require(headingHeight + memberRow.height <= maxTableHeight) {
                    context.getString(R.string.pdf_assignment_name_too_long)
                }
                if (used + memberRow.height > maxTableHeight && rows.isNotEmpty()) {
                    fragments += Team(supervisor, residentRow, rows.toList())
                    rows = mutableListOf()
                    used = headingHeight
                }
                rows += memberRow
                used += memberRow.height
            }
            fragments += Team(supervisor, residentRow, rows.toList())
        }
        // Measure and paginate before drawing; keep the compact header at the top of every page.
        val pages = mutableListOf<MutableList<List<Team>>>()
        var pageRows = mutableListOf<List<Team>>()
        var usedHeight = 0f
        fragments.chunked(columnsPerRow).forEach { tableRow ->
            val rowHeight = tableRow.maxOf { it.height }
            val required = rowHeight + if (pageRows.isEmpty()) 0f else gap
            if (pageRows.isNotEmpty() && usedHeight + required > maxTableHeight) {
                pages += pageRows
                pageRows = mutableListOf()
                usedHeight = 0f
            }
            if (pageRows.isNotEmpty()) usedHeight += gap
            pageRows += tableRow
            usedHeight += rowHeight
        }
        if (pageRows.isNotEmpty()) pages += pageRows
        val document = PdfDocument()
        var openPage: PdfDocument.Page? = null
        try {
            var pageNumber = 0
            var y = tableTop
            fun newPage() {
                openPage?.let { document.finishPage(it) }
                pageNumber++
                val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
                openPage = page
                page.canvas.drawColor(palette.pageBackground)
                page.canvas.drawText(titleText, width - margin, headerBaseline, titlePaint)
                page.canvas.drawText(dateText, margin, headerBaseline, datePaint)
                var baseline = legendTop + padding - legendPaint.fontMetrics.top
                legend?.lines?.forEach { line ->
                    page.canvas.drawText(bidi.unicodeWrap(line, TextDirectionHeuristics.FIRSTSTRONG_LTR),
                        width - margin, baseline, legendPaint)
                    baseline += PdfTextWrapper.lineHeight(legendPaint)
                }
                page.canvas.drawText(bidi.unicodeWrap(footerCredit, TextDirectionHeuristics.FIRSTSTRONG_LTR),
                    width / 2f, creditBaseline, footerCreditPaint)
                val footerText = listOfNotNull(documentLabel, "$pageNumber").joinToString(" • ")
                page.canvas.drawText(bidi.unicodeWrap(footerText,
                    TextDirectionHeuristics.FIRSTSTRONG_LTR), width / 2f, footerBaseline, footer)
                y = tableTop
            }
            pages.forEach { rows ->
                coroutineContext.ensureActive()
                newPage()
                rows.forEach { tableRow ->
                    coroutineContext.ensureActive()
                    val rowHeight = tableRow.maxOf { it.height }
                    val bandWidth = tableRow.size * tableWidth + (tableRow.size - 1) * columnGap
                    val bandLeft = (width - bandWidth) / 2f
                    tableRow.forEachIndexed { column, team ->
                        val canvas = checkNotNull(openPage).canvas
                        val x = bandLeft + bandWidth - tableWidth - column * (tableWidth + columnGap)
                        var cellY = y
                        fun draw(value: Row, paint: Paint, background: Int, textColor: Int) {
                            fill.color = background
                            canvas.drawRect(x, cellY, x + tableWidth, cellY + value.height, fill)
                            if (value.highlighted) {
                                fill.color = Color.rgb(255, 244, 184)
                                canvas.drawRect(x, cellY, x + tableWidth - numberWidth, cellY + value.height, fill)
                            }
                            val p = Paint(paint).apply {
                                color = textColor
                                value.fittedTextSize?.let { textSize = it }
                                if (value.number == null) textAlign = Paint.Align.CENTER
                            }
                            val lineHeight = PdfTextWrapper.lineHeight(p)
                            var baseline = cellY + (value.height - value.lines.size * lineHeight) / 2f - p.fontMetrics.top
                            value.lines.forEach { line ->
                                canvas.drawText(bidi.unicodeWrap(line, TextDirectionHeuristics.FIRSTSTRONG_LTR),
                                    if (value.number == null) x + tableWidth / 2f else x + tableWidth - numberWidth - padding, baseline, p)
                                baseline += lineHeight
                            }
                            value.number?.let { n ->
                                canvas.drawText(com.hos.rushdpatients.util.ArabicNumbers.toAscii(n.toString()), x + tableWidth - numberWidth / 2f,
                                    cellY + (value.height - PdfTextWrapper.lineHeight(numberPaint)) / 2f - numberPaint.fontMetrics.top,
                                    numberPaint)
                            }
                            canvas.drawLine(x, cellY + value.height, x + tableWidth, cellY + value.height, border)
                            cellY += value.height
                        }
                        draw(team.supervisor, namePaint, palette.titleHeader, Color.WHITE)
                        team.residentSummary?.let { draw(it, residentPaint, palette.teamSubheader, palette.text) }
                        team.members.forEachIndexed { i, member ->
                            draw(member, namePaint, if (options.rowShading == PdfRowShading.NONE || i % 2 == 0) palette.pageBackground else palette.zebra, palette.text)
                        }
                        var fillerIndex = team.members.size
                        while (cellY < y + rowHeight - .01f) {
                            val fillerHeight = minOf(PdfTextWrapper.lineHeight(namePaint) + 2 * padding, y + rowHeight - cellY)
                            draw(Row(emptyList(), fillerHeight), namePaint,
                                if (options.rowShading == PdfRowShading.NONE || fillerIndex++ % 2 == 0) palette.pageBackground else palette.zebra, palette.text)
                        }
                    }
                    y += rowHeight + gap
                }
            }
            openPage?.let { document.finishPage(it) }
            openPage = null
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { document.writeTo(it) }
            return outputFile
        } finally {
            openPage?.let { document.finishPage(it) }
            document.close()
        }
    }
}
