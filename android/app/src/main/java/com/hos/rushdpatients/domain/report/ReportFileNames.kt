package com.hos.rushdpatients.domain.report

import com.hos.rushdpatients.util.ShiftDate
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Public artifact names use the captured report day, never device time or internal route IDs. */
object ReportFileNames {
    private val arabicMonth = DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("ar-SY"))

    fun pdf(date: LocalDate, route: String = "general", draft: Boolean = false,
        supervisorName: String? = null, demo: Boolean = false): String = buildString {
        append(when (route) {
            "assignments" -> "توزيع مرضى شهر (${date.format(arabicMonth)})"
            "resident-assignments" -> "توزيع الأطباء المقيمين"
            else -> "مناوبة (${ShiftDate.arabicWeekday(date)})"
        })
        append(' ').append(date.format(DateTimeFormatter.ISO_LOCAL_DATE))
        when {
            route == "unassigned" -> append("_Unassigned")
            route.startsWith("supervisor:") -> {
                val name = supervisorName.orEmpty().replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
                    .trim('_', '-').take(60).ifBlank { "Unnamed" }
                append("_Supervisor_").append(name)
            }
        }
        if (draft) append("_DRAFT")
        if (demo) append("_DEMO")
        append(".pdf")
    }
}
