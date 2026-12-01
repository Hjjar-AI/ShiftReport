package com.hos.rushdpatients.domain.sort

import com.hos.rushdpatients.data.model.DiagnosisType
import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.testutil.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class PatientComparatorsTest {

    private val doctors = mapOf(
        "d-ahmed" to "د. أحمد",
        "d-sara" to "د. سارة"
    )

    @Test
    fun `default sorts priority groups by gender and name while saved diagnosis ties retain their order`() {
        val womenWithSameName = listOf(
            "addiction" to DiagnosisType.ADDICTION,
            "dual" to DiagnosisType.DUAL,
            "psychiatric" to DiagnosisType.PSYCHIATRIC
        ).map { (id, type) -> Fixtures.patient(id, name = "بندق", gender = Gender.FEMALE, diagnosisType = type) }
        val group = womenWithSameName + listOf(
            Fixtures.patient("first-name", name = "أرز", gender = Gender.FEMALE, diagnosisType = DiagnosisType.ADDICTION),
            Fixtures.patient("man", name = "أرز", gender = Gender.MALE)
        )
        val priority = group.map { it.copy(id = "star-${it.id}", isPriority = true) }
        val patients = group + priority

        val ordered = PatientComparators.ordered(patients, SortSpec.DEFAULT, doctors)
        val expected = listOf("first-name", "addiction", "dual", "psychiatric", "man")
        assertEquals(expected.map { "star-$it" } + expected, ordered.map { it.id })
        assertEquals((1..patients.size).toList(), ordered.map { it.sortOrder })
        assertEquals(List(patients.size) { 1 }, patients.map { it.sortOrder })

        val savedDiagnosisSort = SortSpec(listOf(
            SortLevel(SortField.GENDER, SortDirection.DESC),
            SortLevel(SortField.NAME),
            SortLevel(SortField.DIAGNOSIS)
        ))
        val savedExpected = listOf("first-name", "psychiatric", "dual", "addiction", "man")
        assertEquals(savedExpected.map { "star-$it" } + savedExpected,
            PatientComparators.ordered(patients, savedDiagnosisSort, doctors).map { it.id })
    }

    @Test
    fun `empty spec sorts by sortOrder`() {
        val patients = listOf(
            Fixtures.patient(id = "c", sortOrder = 3),
            Fixtures.patient(id = "a", sortOrder = 1),
            Fixtures.patient(id = "b", sortOrder = 2)
        )
        val sorted = patients.sortedWith(
            PatientComparators.forSpec(SortSpec.EMPTY, doctors)
        )
        assertEquals(listOf("a", "b", "c"), sorted.map { it.id })
    }

    @Test
    fun `name ascending sorts alphabetically`() {
        val patients = listOf(
            Fixtures.patient(id = "1", name = "حسن"),
            Fixtures.patient(id = "2", name = "أحمد"),
            Fixtures.patient(id = "3", name = "سعد")
        )
        val spec = SortSpec(listOf(SortLevel(SortField.NAME, SortDirection.ASC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        assertEquals(listOf("2", "1", "3"), sorted.map { it.id })
    }

    @Test
    fun `name descending sorts reverse alphabetically`() {
        val patients = listOf(
            Fixtures.patient(id = "1", name = "حسن"),
            Fixtures.patient(id = "2", name = "أحمد"),
            Fixtures.patient(id = "3", name = "سعد")
        )
        val spec = SortSpec(listOf(SortLevel(SortField.NAME, SortDirection.DESC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        assertEquals(listOf("3", "1", "2"), sorted.map { it.id })
    }

    @Test
    fun `gender ascending puts males first`() {
        val patients = listOf(
            Fixtures.patient(id = "1", gender = Gender.FEMALE),
            Fixtures.patient(id = "2", gender = Gender.MALE),
            Fixtures.patient(id = "3", gender = Gender.FEMALE)
        )
        val spec = SortSpec(listOf(SortLevel(SortField.GENDER, SortDirection.ASC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        assertEquals(Gender.MALE, sorted.first().gender)
    }

    @Test
    fun `initialDiagnosis custom order puts psycho before addiction`() {
        val patients = listOf(
            Fixtures.patient(id = "1", diagnosisType = com.hos.rushdpatients.data.model.DiagnosisType.ADDICTION),
            Fixtures.patient(id = "2", diagnosisType = com.hos.rushdpatients.data.model.DiagnosisType.PSYCHIATRIC),
            Fixtures.patient(id = "3", diagnosisType = com.hos.rushdpatients.data.model.DiagnosisType.DUAL)
        )
        val spec = SortSpec(listOf(SortLevel(SortField.DIAGNOSIS, SortDirection.ASC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        // CustomOrder.DEFAULT = ["نفسي", "إدمان", unknown]
        assertEquals(com.hos.rushdpatients.data.model.DiagnosisType.PSYCHIATRIC, sorted[0].diagnosisType)
        assertEquals(com.hos.rushdpatients.data.model.DiagnosisType.ADDICTION, sorted[1].diagnosisType)
        assertEquals(com.hos.rushdpatients.data.model.DiagnosisType.DUAL, sorted[2].diagnosisType)
    }

    @Test
    fun `days ascending puts shorter stays first`() {
        val patients = listOf(
            Fixtures.patient(id = "1", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(10)),
            Fixtures.patient(id = "2", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(3)),
            Fixtures.patient(id = "3", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(7))
        )
        val spec = SortSpec(listOf(SortLevel(SortField.DAYS_OF_ADMITTANCE, SortDirection.ASC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        assertEquals(listOf(4, 8, 11), sorted.map { it.admittanceDays })
    }

    @Test
    fun `days descending puts longer stays first`() {
        val patients = listOf(
            Fixtures.patient(id = "1", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(10)),
            Fixtures.patient(id = "2", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(3)),
            Fixtures.patient(id = "3", admittanceDate = com.hos.rushdpatients.util.ShiftDate.current().minusDays(7))
        )
        val spec = SortSpec(listOf(SortLevel(SortField.DAYS_OF_ADMITTANCE, SortDirection.DESC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        assertEquals(listOf(11, 8, 4), sorted.map { it.admittanceDays })
    }

    @Test
    fun `multi-level sort applies levels in order`() {
        val patients = listOf(
            Fixtures.patient(id = "1", gender = Gender.FEMALE, name = "حسن"),
            Fixtures.patient(id = "2", gender = Gender.MALE, name = "سعد"),
            Fixtures.patient(id = "3", gender = Gender.FEMALE, name = "أحمد"),
            Fixtures.patient(id = "4", gender = Gender.MALE, name = "بكر")
        )
        val spec = SortSpec(
            listOf(
                SortLevel(SortField.GENDER, SortDirection.ASC),
                SortLevel(SortField.NAME, SortDirection.ASC)
            )
        )
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        // Males first, alphabetically: بكر (4), سعد (2)
        // Then females, alphabetically: أحمد (3), حسن (1)
        assertEquals(listOf("4", "2", "3", "1"), sorted.map { it.id })
    }

    @Test
    fun `supervisor sort uses doctor name lookup`() {
        val patients = listOf(
            Fixtures.patient(id = "1", responsibleSpecialistId = "d-sara"),
            Fixtures.patient(id = "2", responsibleSpecialistId = "d-ahmed")
        )
        val spec = SortSpec(listOf(SortLevel(SortField.SUPERVISOR, SortDirection.ASC)))
        val sorted = patients.sortedWith(PatientComparators.forSpec(spec, doctors))
        // أحمد < سارة
        assertEquals("d-ahmed", sorted.first().responsibleSpecialistId)
    }
}
