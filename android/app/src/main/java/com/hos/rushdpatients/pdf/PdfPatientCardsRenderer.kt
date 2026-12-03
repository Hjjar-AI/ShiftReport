package com.hos.rushdpatients.pdf

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.compose.ui.graphics.toArgb
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.data.model.PatientBadgePriority
import com.hos.rushdpatients.domain.task.PatientTasks
import com.hos.rushdpatients.domain.report.ReportSummary
import com.hos.rushdpatients.domain.report.ReportRosterLabel
import com.hos.rushdpatients.ui.theme.LightClinicalColors
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/** A5 cards with full-width demographics and clinical panels flowing down two RTL columns. */
internal class PdfPatientCardsRenderer(private val fonts: PdfFonts) {
    private val width = PdfPaperSize.A5.widthPoints
    private val height = PdfPaperSize.A5.heightPoints
    private val margin = 4f * 72f / 25.4f
    private val topMargin = 12f * 72f / 25.4f
    private val bottomMargin = 8f * 72f / 25.4f
    private val padding = 5f
    private val titlePadding = 2f
    private val navigationPadding = 5f
    private val navigationInset = 2f
    private val gap = 4f
    private val sectionColumnGap = 8f
    private val left = margin + padding
    private val right = width - margin - padding
    private val cardBottom: Float get() = height - if (isIndexPage) bottomMargin else
        maxOf(bottomMargin, PdfTextWrapper.lineHeight(navigation) + 2 * navigationPadding + 2 * navigationInset)
    private val bidi = BidiFormatter.getInstance()
    private val clinicalBidi = BidiFormatter.getInstance(true)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14f
        typeface = fonts.regular
        textAlign = Paint.Align.RIGHT
    }
    private val heading = Paint(body).apply {
        typeface = fonts.bold
        textSize = 14.5f
    }
    private val name = Paint(heading).apply { textSize = 17f; textAlign = Paint.Align.CENTER }
    private val cardNumber = Paint(name).apply { textAlign = Paint.Align.RIGHT }
    private val panelHeading = Paint(heading).apply { textSize = 15f }
    private val navigation = Paint(heading).apply { textSize = 12f; textAlign = Paint.Align.CENTER }
    private val footer = Paint(body).apply { textSize = 8.5f; textAlign = Paint.Align.CENTER }
    private val bottom: Float get() = cardBottom - padding
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.5f
    }
    private lateinit var palette: PdfPalette.Resolved
    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var pageIndex = -1
    private var isIndexPage = true
    private var pageTotal = 0
    private var generatedLabel = ""
    private var shiftDateLabel = ""
    private var indexSummaryLabel = ""
    private var y = margin
    private val canvas: Canvas get() = checkNotNull(page).canvas

    private data class Anchor(val page: Int, val top: Float)
    private data class IndexEntry(val page: Int, val rect: RectF)
    private data class CardPage(val patientIndex: Int, val page: Int, val rects: List<RectF>)
    private data class BadgeCell(val width: Float, val lines: List<String>, val foreground: Int, val background: Int, val border: Int)
    private data class PanelLine(val text: String, val badge: BadgeCell? = null)
    private data class Section(
        val title: String, val text: String, val keepTogether: Boolean = false,
        val alwaysShow: Boolean = false, val alignByTextDirection: Boolean = false,
        val badgeCells: List<BadgeCell> = emptyList()
    )

    suspend fun export(
        patients: List<Patient>, doctors: List<Doctor>, summary: ReportSummary,
        residentNames: Map<String, String>, supervisorNames: Map<String, String>,
        options: PdfExportOptions, outputFile: File, documentLabel: String?
    ): File {
        val count = render(patients, doctors, summary, residentNames, supervisorNames,
            options, outputFile, documentLabel, totalPages = 0)
        PdfPatientCardsRenderer(fonts).render(patients, doctors, summary, residentNames,
            supervisorNames, options, outputFile, documentLabel, totalPages = count)
        return outputFile
    }

    private suspend fun render(
        patients: List<Patient>, doctors: List<Doctor>, summary: ReportSummary,
        residentNames: Map<String, String>, supervisorNames: Map<String, String>,
        options: PdfExportOptions, outputFile: File, documentLabel: String?, totalPages: Int
    ): Int {
        pageTotal = totalPages
        generatedLabel = PdfReportContext.createdAt(options)
        shiftDateLabel = com.hos.rushdpatients.util.ShiftDate.arabicLabel(summary.shiftDate)
        // Preserve the totals' bullet spacing in the single-line header.
        indexSummaryLabel = "المرضى: ${summary.patientCount} (نفسي: ${summary.psychoCount})" +
            " \u00a0•\u00a0مرافقون: ${summary.escortCount}"
        // A5 portrait is enforced here for every caller, independently of saved table options.
        palette = PdfPalette.resolve(options)
        body.color = palette.text
        heading.color = palette.titleHeader
        panelHeading.color = palette.titleHeader
        navigation.color = palette.text
        name.color = Color.WHITE
        cardNumber.color = name.color
        outline.color = palette.border
        val entries = mutableListOf<IndexEntry>()
        val destinations = mutableListOf<Anchor>()
        val links = mutableListOf<PdfInternalLinks.Link>()
        val cardPages = mutableListOf<CardPage>()
        try {
            newPage(documentLabel, index = true)
            if (doctors.isNotEmpty()) {
                val roster = ReportRosterLabel.linesForDoctors(doctors, " / ")
                    .joinToString(" • ").replace('\n', ' ').replace('\r', ' ')
                indexRoster(roster, documentLabel)
            }
            val indexGap = 5f
            val tilePadding = 2f
            val rowHeight = 28f
            val tileWidth = (right - left - 2 * indexGap) / 3f
            var firstPatient = 0
            while (firstPatient < patients.size) {
                coroutineContext.ensureActive()
                if (y + rowHeight > bottom) newPage(documentLabel, index = true)
                val capacity = ((bottom - y + 1f) / (rowHeight + 1f)).toInt()
                check(capacity > 0) { "اسم المريض أطول من مساحة صفحة الفهرس" }
                val count = minOf(patients.size - firstPatient, capacity * 3)
                val rows = (count + 2) / 3
                val gridTop = y
                // Fill each RTL column downward before advancing to the next column.
                repeat(count) { offset ->
                    val patient = patients[firstPatient + offset]
                    val text = "${patientNumber(patient)} ${patient.displayName}"
                    val basePaint = Paint(heading).apply { textSize = 15f }
                    val availableWidth = tileWidth - 2 * tilePadding
                    val availableHeight = rowHeight - 2 * tilePadding
                    fun fits(paint: Paint): Boolean = PdfTextWrapper.wrap(text, paint, availableWidth).size *
                        PdfTextWrapper.lineHeight(paint) <= availableHeight
                    val paint = PdfTextFitter.fit(basePaint, minimumSize = 1f, fits = ::fits)
                    check(fits(paint)) { "اسم المريض أطول من مساحة خلية الفهرس" }
                    val wrapped = PdfTextWrapper.wrap(text, paint, availableWidth)
                    val column = offset / rows
                    val top = gridTop + (offset % rows) * (rowHeight + 1f)
                    val end = right - column * (tileWidth + indexGap)
                    val rect = RectF(end - tileWidth, top, end, top + rowHeight)
                    if (column == 1) {
                        fill.color = palette.teamSubheader
                        canvas.drawRoundRect(rect, 3f, 3f, fill)
                    }
                    canvas.drawRoundRect(rect, 3f, 3f, outline)
                    val textHeight = wrapped.size * PdfTextWrapper.lineHeight(paint)
                    canvas.save()
                    canvas.clipRect(rect.left + tilePadding, rect.top + tilePadding,
                        rect.right - tilePadding, rect.bottom - tilePadding)
                    wrapped.forEachIndexed { lineIndex, line ->
                        canvas.drawText(directed(line), end - tilePadding,
                            top + (rowHeight - textHeight) / 2f + lineIndex * PdfTextWrapper.lineHeight(paint) - paint.fontMetrics.top, paint)
                    }
                    canvas.restore()
                    entries += IndexEntry(pageIndex, rect)
                }
                firstPatient += count
                y = gridTop + rows * (rowHeight + 1f)
            }
            patients.forEachIndexed { index, patient ->
                coroutineContext.ensureActive()
                val entry = entries[index]
                val number = clinicalRtl(patientNumber(patient))
                val numberRight = right - padding
                val nameSideInset = padding + cardNumber.measureText(number) + gap
                val nameWidth = right - left - 2 * nameSideInset
                val nameCenter = (left + right) / 2f
                val nameLineHeight = PdfTextWrapper.lineHeight(name)
                val firstTitle = PdfTextWrapper.wrap(patient.displayName, name, nameWidth)
                val continuationTitle by lazy {
                    PdfTextWrapper.wrap("${patient.displayName} (تتمة)", name, nameWidth)
                }
                fun titleHeight(lines: List<String>) = lines.size * nameLineHeight + 2 * titlePadding
                fun cardHeader(continuing: Boolean = true) {
                    val lines = if (continuing) continuationTitle else firstTitle
                    val band = RectF(left, y, right, y + titleHeight(lines))
                    check(band.bottom + gap + 2 * PdfTextWrapper.lineHeight(heading) <= bottom) {
                        "اسم المريض أطول من مساحة البطاقة"
                    }
                    fill.color = palette.titleHeader
                    canvas.drawRoundRect(band, 3f, 3f, fill)
                    val firstBaseline = band.top + titlePadding - name.fontMetrics.top
                    canvas.drawText(number, numberRight, firstBaseline, cardNumber)
                    lines.forEachIndexed { lineIndex, line ->
                        canvas.drawText(clinicalRtl(line), nameCenter, firstBaseline + lineIndex * nameLineHeight, name)
                    }
                    links += PdfInternalLinks.Link(pageIndex, band, entry.page, entry.rect.top, fitPage = true)
                    y = band.bottom + gap
                    cardPages += CardPage(index, pageIndex, drawNavigation(index, patients.size))
                }
                newPage(documentLabel, index = false)
                destinations += Anchor(pageIndex, topMargin)
                cardHeader(continuing = false)
                // RTL introduction: patient identity, admission, responsible team.
                val columnGap = 6f
                val columnWidth = (right - left - 2 * columnGap) / 3f
                val teamNames = listOfNotNull(
                    patient.responsibleSpecialistId?.let(supervisorNames::get)?.takeIf(String::isNotBlank),
                    patient.responsibleResidentId?.let(residentNames::get)?.takeIf(String::isNotBlank)
                ).map { it.replace('\n', ' ').replace('\r', ' ') }
                val introColumns = listOf(
                    Triple("الفريق المسؤول", teamNames.joinToString("\n"), left + columnWidth),
                    Triple("القبول",
                        PdfPatientContent.buildAdmitCell(patient, summary.shiftDate, includeNumber = false,
                            dayLabel = "يوم إقامة"), left + 2 * columnWidth + columnGap),
                    Triple("بيانات المريض", PdfPatientContent.buildPatientCell(patient, includeName = false,
                        reportDate = summary.shiftDate, includePriority = false), right)
                )
                val introLines = introColumns.mapIndexed { column, value ->
                    if (column == 0) teamNames else PdfTextWrapper.wrap(value.second, body, columnWidth)
                }
                val teamPaints = teamNames.map { PdfTextFitter.singleLine(directed(it), body, columnWidth) }
                val admissionPaint = Paint(heading).apply { color = body.color }
                val admissionNumber = patient.admittanceNumber
                val admissionOffset = heading.measureText(directed("القبول")) + heading.measureText(" ")
                val admissionInline = admissionNumber.isNotBlank() && '\n' !in admissionNumber && '\r' !in admissionNumber &&
                    admissionOffset + admissionPaint.measureText(directed(admissionNumber)) <= columnWidth
                val introTitleLines = introColumns.mapIndexed { column, value ->
                    if (column == 1 && admissionNumber.isNotBlank() && !admissionInline)
                        listOf("القبول") + PdfTextWrapper.wrap(admissionNumber, admissionPaint, columnWidth)
                    else PdfTextWrapper.wrap(value.first, heading, columnWidth)
                }
                val introTitleHeight = introTitleLines.maxOf { it.size } * PdfTextWrapper.lineHeight(heading)
                val lineHeight = PdfTextWrapper.lineHeight(body)
                fun introHeadings() {
                    if (y + introTitleHeight + gap + lineHeight > bottom) {
                        error("اسم المريض أطول من مساحة البطاقة")
                    }
                    introTitleLines.forEachIndexed { column, lines ->
                        lines.forEachIndexed { lineIndex, line ->
                            val paint = if (column == 1 && lineIndex > 0) admissionPaint else heading
                            canvas.drawText(directed(line), introColumns[column].third,
                                y + lineIndex * PdfTextWrapper.lineHeight(heading) - paint.fontMetrics.top, paint)
                        }
                    }
                    if (admissionInline) canvas.drawText(directed(admissionNumber), introColumns[1].third - admissionOffset,
                        y - admissionPaint.fontMetrics.top, admissionPaint)
                    y += introTitleHeight + gap
                }
                introHeadings()
                for (lineIndex in 0 until (introLines.maxOfOrNull { it.size } ?: 0)) {
                    if (y + lineHeight > bottom) {
                        newPage(documentLabel, index = false)
                        cardHeader()
                        introHeadings()
                    }
                    introLines.forEachIndexed { column, lines ->
                        lines.getOrNull(lineIndex)?.let { line ->
                            val paint = if (column == 0) teamPaints[lineIndex] else body
                            canvas.drawText(directed(line), introColumns[column].third, y - paint.fontMetrics.top, paint)
                        }
                    }
                    y += lineHeight
                }
                y += gap
                val tasks = PatientTasks.orderedForDisplay(patient.tasks)
                val taskText = tasks.groupBy { PatientTasks.statusLabel(it) }
                    .entries.joinToString("\n") { (status, group) ->
                        "$status (${group.size})\n" + group.joinToString("\n") { task ->
                            "• " + task.description
                        }
                    }
                val badgePaint = Paint(body).apply { typeface = fonts.bold }
                val badgeLineHeight = PdfTextWrapper.lineHeight(badgePaint)
                val badgeXPadding = 4f
                val badgeYPadding = 2f
                val badgeGap = 4f
                val maximumBadgeWidth = (right - left - sectionColumnGap) / 2f
                val badgeLabels = buildList<Pair<String, PatientBadgePriority?>> {
                    if (patient.isPriority) add("[أولوية]" to null)
                    patient.badges.filter { it.text.isNotBlank() }.forEach { badge ->
                        val severity = badge.priority?.takeUnless { it == PatientBadgePriority.LOW }?.arabicLabel
                        add((if (severity != null) "${badge.text} • $severity" else badge.text) to badge.priority)
                    }
                }
                val badgeCells = badgeLabels.map { (label, priority) ->
                    val (foreground, background, border) = when (priority) {
                        PatientBadgePriority.HIGH -> with(LightClinicalColors) {
                            Triple(onUrgentContainer.toArgb(), urgentContainer.toArgb(), urgent.toArgb())
                        }
                        PatientBadgePriority.MEDIUM -> with(LightClinicalColors) {
                            Triple(onWarningContainer.toArgb(), warningContainer.toArgb(), warning.toArgb())
                        }
                        PatientBadgePriority.LOW, null -> Triple(palette.text, palette.summary, palette.border)
                    }
                    val cellWidth = minOf(maximumBadgeWidth,
                        label.lineSequence().maxOf { badgePaint.measureText(clinicalRtl(it)) } + 2 * badgeXPadding)
                    BadgeCell(cellWidth, PdfTextWrapper.wrap(label, badgePaint, cellWidth - 2 * badgeXPadding),
                        foreground, background, border)
                }
                val taskSection = Section("المهام (${tasks.size})", taskText, keepTogether = true)
                val sections = listOf(
                    Section("التشخيص • ${patient.diagnosisType.arabicLabel}", patient.initialDiagnosis, alwaysShow = true)
                ) + listOfNotNull(
                    badgeCells.takeIf { it.isNotEmpty() }?.let {
                        Section("الشارات والأولوية", "", keepTogether = true, badgeCells = it)
                    }
                ) + listOf(
                    Section(PdfStrings.HEADER_TREATMENT, patient.treatmentPlan, alignByTextDirection = true),
                    Section("المتابعة", patient.followUp),
                    Section("ملاحظات أخرى", patient.otherNotes)
                ) + patient.effectiveLabGroups.map { group ->
                    val label = com.hos.rushdpatients.data.model.PatientLabGroups.heading(group)
                    Section(listOf("التحاليل", label).filter(String::isNotBlank).joinToString(" • "),
                        group.results, keepTogether = true, alwaysShow = label.isNotBlank(), alignByTextDirection = true)
                }
                val orderedSections = sections + taskSection
                val visibleSections = orderedSections.filter { it.alwaysShow || it.text.isNotBlank() || it.badgeCells.isNotEmpty() }
                suspend fun drawPanelColumns(panels: List<Section>) {
                    val cellWidth = (right - left - sectionColumnGap) / 2f
                    val panelBody = Paint(body).apply { color = Color.BLACK }
                    val leftAlignedBody = Paint(panelBody).apply { textAlign = Paint.Align.LEFT }
                    val panelTextLineHeight = PdfTextWrapper.lineHeight(panelBody)
                    val panelGap = 3f
                    val labelXPadding = 3f
                    val labelYPadding = 1.5f
                    val labelLineHeight = PdfTextWrapper.lineHeight(panelHeading)
                    val freshTop = topMargin + padding + titleHeight(continuationTitle) + gap
                    val columnY = floatArrayOf(y, y)
                    var column = 0
                    val panelRule = Paint(outline).apply { color = 0xFF7E8B9C.toInt(); strokeWidth = .5f }
                    panels.forEach { section ->
                        val lines = if (section.badgeCells.isNotEmpty()) {
                            section.badgeCells.flatMap { cell -> cell.lines.map { PanelLine(it, cell) } }
                        } else if (section.text.isBlank()) emptyList() else {
                            PdfTextWrapper.wrap(section.text, panelBody, cellWidth).map { PanelLine(it) }
                        }
                        val panelLineHeight = if (section.badgeCells.isNotEmpty())
                            badgeLineHeight + 2 * badgeYPadding + badgeGap else panelTextLineHeight
                        var offset = 0
                        var first = true
                        while (first || offset < lines.size) {
                            coroutineContext.ensureActive()
                            val label = section.title + if (offset > 0) " (تابع)" else ""
                            val labels = PdfTextWrapper.wrap(label, panelHeading, cellWidth - 2 * labelXPadding)
                            val labelHeight = labels.size * labelLineHeight + 2 * labelYPadding
                            val minimum = panelGap + labelHeight + if (offset < lines.size) panelLineHeight else 0f
                            val fullHeight = panelGap + labelHeight + (lines.size - offset) * panelLineHeight + panelGap
                            val required = if (first && section.keepTogether && fullHeight <= bottom - freshTop) fullHeight else minimum
                            // Read down the right column, then the left; never backfill earlier columns.
                            while (columnY[column] + required > bottom) {
                                if (column == 0) column = 1 else {
                                    newPage(documentLabel, index = false); cardHeader()
                                    columnY.fill(y)
                                    column = 0
                                    check(y + required <= bottom) { "عنوان القسم أطول من مساحة البطاقة" }
                                }
                            }
                            val top = columnY[column] + panelGap
                            check(top + labelHeight + (if (offset < lines.size) panelLineHeight else 0f) <= bottom) {
                                "عنوان القسم أطول من مساحة البطاقة"
                            }
                            val end = right - column * (cellWidth + sectionColumnGap)
                            val start = end - cellWidth
                            canvas.drawLine(start + 2f, columnY[column], end - 2f, columnY[column], panelRule)
                            fill.color = palette.teamSubheader
                            canvas.drawRoundRect(start, top, end, top + labelHeight, 2.5f, 2.5f, fill)
                            labels.forEachIndexed { index, line ->
                                canvas.drawText(clinicalRtl(line), end - labelXPadding,
                                    top + labelYPadding + index * labelLineHeight - panelHeading.fontMetrics.top, panelHeading)
                            }
                            val capacity = ((bottom - top - labelHeight) / panelLineHeight).toInt().coerceAtLeast(0)
                            val take = minOf(capacity, lines.size - offset)
                            check(offset == lines.size || take > 0) { "لا توجد مساحة لعرض المحتوى" }
                            val bodyTop = top + labelHeight
                            // Paint each visible badge slice together, including across column/page breaks.
                            var badgeStart = 0
                            while (badgeStart < take) {
                                val badge = lines[offset + badgeStart].badge ?: break
                                var badgeEnd = badgeStart + 1
                                while (badgeEnd < take && lines[offset + badgeEnd].badge === badge) badgeEnd++
                                val rect = RectF(end - badge.width, bodyTop + badgeStart * panelLineHeight,
                                    end, bodyTop + badgeEnd * panelLineHeight - badgeGap)
                                val background = Paint(fill).apply { color = badge.background }
                                val border = Paint(outline).apply { color = badge.border }
                                canvas.drawRoundRect(rect, 5f, 5f, background)
                                canvas.drawRoundRect(rect, 5f, 5f, border)
                                badgeStart = badgeEnd
                            }
                            repeat(take) { index ->
                                val line = lines[offset + index]
                                val badge = line.badge
                                if (badge != null) {
                                    val textPaint = Paint(badgePaint).apply { color = badge.foreground }
                                    canvas.drawText(clinicalRtl(line.text), end - badgeXPadding,
                                        bodyTop + index * panelLineHeight + badgeYPadding - textPaint.fontMetrics.top,
                                        textPaint)
                                } else {
                                    val leftAlign = section.alignByTextDirection &&
                                        !TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(line.text, 0, line.text.length)
                                    canvas.drawText(
                                        if (leftAlign) "\u200E${line.text}" else clinicalRtl(line.text),
                                        if (leftAlign) start else end,
                                        bodyTop + index * panelLineHeight - panelBody.fontMetrics.top,
                                        if (leftAlign) leftAlignedBody else panelBody
                                    )
                                }
                            }
                            offset += take
                            columnY[column] = top + labelHeight + take * panelLineHeight + panelGap
                            first = false
                        }
                    }
                    y = columnY.maxOrNull() ?: y
                }
                // The card layout is fixed for every caller, including demo and saved preferences.
                drawPanelColumns(visibleSections)
            }
            entries.forEachIndexed { index, entry ->
                val destination = destinations[index]
                links += PdfInternalLinks.Link(entry.page, entry.rect, destination.page, destination.top, fitPage = true)
            }
            cardPages.forEach { card ->
                val indexEntry = entries[card.patientIndex]
                val previous = destinations.getOrNull(card.patientIndex - 1)
                val next = destinations.getOrNull(card.patientIndex + 1)
                previous?.let { links += PdfInternalLinks.Link(card.page, card.rects[0], it.page, it.top, fitPage = true) }
                links += PdfInternalLinks.Link(card.page, card.rects[1], indexEntry.page, indexEntry.rect.top, fitPage = true)
                next?.let { links += PdfInternalLinks.Link(card.page, card.rects[2], it.page, it.top, fitPage = true) }
            }
            finishPage()
            if (pageTotal > 0) {
                check(pageTotal == pageIndex + 1) { "تغير عدد صفحات التقرير؛ أعد التصدير" }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { document.writeTo(it) }
                coroutineContext.ensureActive()
                PdfInternalLinks.append(outputFile, links, height.toFloat())
            }
            return pageIndex + 1
        } finally {
            finishPage()
            document.close()
        }
    }

    private fun finishPage() {
        page?.let { document.finishPage(it) }
        page = null
    }

    private suspend fun newPage(documentLabel: String?, index: Boolean) {
        coroutineContext.ensureActive()
        finishPage()
        pageIndex++
        isIndexPage = index
        page = document.startPage(PdfDocument.PageInfo.Builder(width, height, pageIndex + 1).create())
        canvas.drawColor(palette.pageBackground)
        fill.color = palette.pageBackground
        var pageTop = if (index) 10f * 72f / 25.4f else topMargin
        if (index) {
            val totalsText = directed(indexSummaryLabel)
            val dateText = clinicalRtl(shiftDateLabel)
            val headerWidth = right - left - gap
            val minimumDateSize = 10f
            val dateBasePaint = Paint(heading).apply {
                textSize = minimumDateSize
                textAlign = Paint.Align.LEFT
            }
            val totalsWidth = headerWidth - dateBasePaint.measureText(dateText)
            val totalsPaint = PdfTextFitter.singleLine(
                totalsText, Paint(heading).apply { textSize = 17f }, totalsWidth, minimumSize = 1f
            )
            dateBasePaint.textSize = 15f
            val dateWidth = headerWidth - totalsPaint.measureText(totalsText)
            val datePaint = PdfTextFitter.singleLine(
                dateText, dateBasePaint, dateWidth, minimumSize = minimumDateSize
            )
            // Center both labels on a shared baseline in the existing header space.
            val metrics = if (totalsPaint.textSize >= datePaint.textSize) {
                totalsPaint.fontMetrics
            } else {
                datePaint.fontMetrics
            }
            pageTop = maxOf(pageTop, metrics.bottom - metrics.top + titlePadding)
            val baseline = topMargin + (pageTop - metrics.top - metrics.bottom) / 2f
            pageTop += topMargin
            canvas.drawText(totalsText, right, baseline, totalsPaint)
            canvas.drawText(dateText, left, baseline, datePaint)
        }
        val card = RectF(margin, pageTop, width - margin, cardBottom)
        canvas.drawRoundRect(card, 4f, 4f, fill)
        canvas.drawRoundRect(card, 4f, 4f, outline)
        y = pageTop + padding
        footer.color = palette.text
        // Patient pages omit footer metadata; DEMO/DRAFT labels stay above every card.
        val label = if (index) {
            listOfNotNull(documentLabel, generatedLabel).joinToString(" • ")
        } else documentLabel?.takeIf { it.isNotBlank() }
        if (label != null) {
            val labelPaint = PdfTextFitter.singleLine(directed(label), footer, width - 2 * margin)
            val centerY = if (index) height - bottomMargin / 2f else pageTop / 2f
            val baseline = centerY - (labelPaint.fontMetrics.top + labelPaint.fontMetrics.bottom) / 2f
            canvas.drawText(directed(label), width / 2f, baseline, labelPaint)
        }
    }

    /** Compact footer buttons keep the same destinations on every patient/continuation page. */
    private fun drawNavigation(patientIndex: Int, total: Int): List<RectF> {
        val labels = listOf("السابق", "الفهرس", "التالي")
        val buttonHeight = PdfTextWrapper.lineHeight(navigation) + 2 * navigationPadding
        val centerY = (cardBottom + height) / 2f
        val navTop = centerY - buttonHeight / 2f
        val navBottom = centerY + buttonHeight / 2f
        val buttonWidth = labels.maxOf { navigation.measureText(directed(it)) } + 40f
        val buttonGap = 20f
        val groupRight = width / 2f + (3 * buttonWidth + 2 * buttonGap) / 2f
        return labels.mapIndexed { index, label ->
            val end = groupRight - index * (buttonWidth + buttonGap)
            val rect = RectF(end - buttonWidth, navTop, end, navBottom)
            val active = when (index) { 0 -> patientIndex > 0; 2 -> patientIndex < total - 1; else -> true }
            val background = Paint(fill).apply { color = if (active) palette.summary else palette.pageBackground }
            val border = Paint(outline).apply { color = if (active) palette.ruleColor else palette.border }
            val paint = Paint(navigation).apply {
                isUnderlineText = false
                color = if (active) palette.text else palette.ruleColor
            }
            canvas.drawRoundRect(rect, 5f, 5f, background)
            canvas.drawRoundRect(rect, 5f, 5f, border)
            canvas.drawText(directed(if (active) label else "—"), rect.centerX(),
                centerY - (paint.fontMetrics.top + paint.fontMetrics.bottom) / 2f, paint)
            rect
        }
    }

    private suspend fun indexRoster(text: String, documentLabel: String?) {
        val basePaint = Paint(body).apply {
            textSize = 14f
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
        }
        val paint = PdfTextFitter.singleLine(directed(text), basePaint, right - left)
        val lineHeight = PdfTextWrapper.lineHeight(paint)
        if (y + lineHeight > bottom) newPage(documentLabel, index = true)
        canvas.drawText(directed(text), (left + right) / 2f, y - paint.fontMetrics.top, paint)
        y += lineHeight + 2f
    }

    private fun directed(text: String): String = bidi.unicodeWrap(text, TextDirectionHeuristics.FIRSTSTRONG_LTR)

    // Canvas needs an explicit paragraph mark for text without a strong RTL character.
    private fun clinicalRtl(text: String): String =
        "\u200F" + clinicalBidi.unicodeWrap(text, TextDirectionHeuristics.FIRSTSTRONG_RTL)

    // The logical closing parenthesis mirrors to an opening parenthesis in RTL.
    private fun patientNumber(patient: Patient): String = "${patient.sortOrder})"
}
