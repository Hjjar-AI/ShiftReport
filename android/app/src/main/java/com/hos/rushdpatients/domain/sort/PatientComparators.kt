package com.hos.rushdpatients.domain.sort

import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.util.ShiftDate
import java.time.LocalDate

object PatientComparators {

    // Keep the diagnosis ranking of saved three-rule definitions independent of today's default.
    private val wardDiagnosisTieBreak = SortSpec(listOf(
        SortLevel(SortField.GENDER, SortDirection.DESC),
        SortLevel(SortField.NAME),
        SortLevel(SortField.DIAGNOSIS)
    ))

    fun forSpec(
        spec: SortSpec,
        doctorNames: Map<String, String>,
        customOrder: CustomOrder = if (spec == wardDiagnosisTieBreak) CustomOrder.WARD_DEFAULT else CustomOrder.DEFAULT
    ): Comparator<Patient> {
        if (spec.isEmpty) {
            return compareBy<Patient> { it.sortOrder }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
        }
        val today = ShiftDate.current()
        return Comparator { a, b ->
            for (level in spec.levels) {
                val cmp = compareLevel(a, b, level, doctorNames, customOrder, today)
                if (cmp != 0) return@Comparator cmp
            }
            a.name.lowercase().compareTo(b.name.lowercase())
                .takeIf { it != 0 } ?: a.id.compareTo(b.id)
        }
    }

    /** Shared ward/report/export order, with consecutive patient numbers. */
    fun ordered(patients: List<Patient>, spec: SortSpec, doctorNames: Map<String, String>): List<Patient> =
        patients.sortedWith(compareByDescending<Patient> { it.isPriority }.then(forSpec(spec, doctorNames)))
            .mapIndexed { index, patient -> patient.copy(sortOrder = index + 1) }

    private fun compareLevel(
        a: Patient,
        b: Patient,
        level: SortLevel,
        doctorNames: Map<String, String>,
        customOrder: CustomOrder,
        today: LocalDate
    ): Int {
        val base = when (level.field) {
            SortField.NAME -> compareName(a, b)
            SortField.GENDER -> compareGender(a, b)
            SortField.DIAGNOSIS -> compareDiagnosis(a, b, customOrder)
            SortField.DAYS_OF_ADMITTANCE -> compareDays(a, b, today)
            SortField.SUPERVISOR -> compareSupervisor(a, b, doctorNames)
        }
        return if (level.direction == SortDirection.DESC) -base else base
    }

    private fun compareName(a: Patient, b: Patient): Int =
        a.name.lowercase().compareTo(b.name.lowercase())

    private fun compareGender(a: Patient, b: Patient): Int =
        when {
            a.gender == b.gender -> 0
            a.gender == Gender.MALE -> -1
            else -> 1
        }

    private fun compareDiagnosis(
        a: Patient,
        b: Patient,
        customOrder: CustomOrder
    ): Int {
        val ra = customOrder.diagnosisRank(a.diagnosisType.arabicLabel)
        val rb = customOrder.diagnosisRank(b.diagnosisType.arabicLabel)
        // Equal diagnosis types defer to the next configured level, not clinical text.
        return ra.compareTo(rb)
    }

    private fun compareDays(a: Patient, b: Patient, today: LocalDate): Int {
        val da = a.admittanceDaysOn(today) ?: 1
        val db = b.admittanceDaysOn(today) ?: 1
        return da.compareTo(db)
    }

    private fun compareSupervisor(
        a: Patient,
        b: Patient,
        doctorNames: Map<String, String>
    ): Int {
        val sa = a.responsibleSpecialistId?.let { doctorNames[it] }.orEmpty()
        val sb = b.responsibleSpecialistId?.let { doctorNames[it] }.orEmpty()
        return sa.lowercase().compareTo(sb.lowercase())
    }
}
