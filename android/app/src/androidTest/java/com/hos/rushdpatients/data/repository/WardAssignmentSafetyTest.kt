package com.hos.rushdpatients.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.data.model.*
import com.hos.rushdpatients.migration.ImportMode
import com.hos.rushdpatients.migration.VbaCsvImporter
import com.hos.rushdpatients.sync.CsvCodec
import java.io.File
import com.hos.rushdpatients.testutil.ClinicalRepositoryFixture
import com.hos.rushdpatients.util.ShiftDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WardAssignmentSafetyTest : ClinicalRepositoryFixture() {
    private fun ward() = WardMutationRepository(db, patients, doctors, shifts, audit, dispatchers)
    @Test fun wrongRoleAddIsRejectedBelowUi() = runBlocking<Unit> {
        seedShift("today", ShiftDate.current())
        rejected { ward().addPatient(Patient(id = "p", name = "شاي", responsibleSpecialistId = admin.id), "today") }
        assertNull(patients.getById("p"))
        assertTrue(db.auditDao().getRecent(10).isEmpty())
    }
    @Test fun roleChangedSinceEditorOpenedBlocksSave() = runBlocking<Unit> {
        seedShift("today", ShiftDate.current())
        ward().addPatient(Patient(id = "p", name = "شاي", responsibleResidentId = admin.id), "today")
        val before = requireNotNull(patients.getById("p"))
        doctors.upsert(admin.copy(clinicalRole = ClinicalRole.SUPERVISOR))
        settings.putBoolean(AppConstants.SETTING_PATIENTS_SYNC_PENDING, false)
        rejected { ward().updatePatient(before.copy(labs = "new"), "today") }
        assertEquals(before, patients.getById("p"))
        assertTrue(db.auditDao().getForPatient("p").isEmpty())
        assertFalse(settings.getBoolean(AppConstants.SETTING_PATIENTS_SYNC_PENDING, true))

        doctors.upsert(admin)
        val supervisor = doctor("supervisor", "صفصاف").copy(clinicalRole = ClinicalRole.SUPERVISOR)
        doctors.upsert(supervisor)
        val latest = before.copy(otherNotes = "ملاحظة حُفظت بعد فتح صفحة التوزيع")
        patients.upsert(latest, "today")
        val second = latest.copy(id = "p2")
        patients.upsert(second, "today")
        shifts.selectCurrent("today")
        val assignments = PatientAssignmentRepository(db, shifts, patients, doctors, authorizer, dispatchers)
        rejected { assignments.updateSupervisors("today", linkedMapOf("p" to supervisor.id, "p2" to admin.id)) }
        assertEquals(latest, patients.getById("p"))
        assertEquals(second, patients.getById("p2"))
        assignments.updateSupervisors("today", mapOf("p" to supervisor.id, "p2" to supervisor.id))
        val updated = requireNotNull(patients.getById("p"))
        assertEquals(supervisor.id, updated.responsibleSpecialistId)
        assertEquals(admin.id, updated.responsibleResidentId)
        assertEquals(latest.otherNotes, updated.otherNotes)
        assertEquals(supervisor.id, patients.getById("p2")?.responsibleSpecialistId)
    }
    @Test fun deletedResponsibleDoctorPreventsRecycleRestore() = runBlocking<Unit> {
        seedShift("today", ShiftDate.current())
        patients.upsert(Patient(id = "p", name = "شاي", responsibleResidentId = admin.id, revision = 1), "today")
        val deleted = patients.softDelete("p", "today")
        doctors.softDelete(admin.id)
        rejected { ward().restorePatient(deleted, "today") }
        assertTrue(requireNotNull(patients.getById("p")).isDeleted)
        assertEquals(deleted.revision, patients.getById("p")?.revision)
    }
    @Test fun staleRolePreventsCopyIntoAnotherSection() = runBlocking<Unit> {
        seedShift("today", ShiftDate.current())
        patients.upsert(Patient(id = "old", name = "شاي", responsibleResidentId = admin.id), "shift-1")
        val source = requireNotNull(patients.getById("old"))
        doctors.upsert(admin.copy(clinicalRole = ClinicalRole.SUPERVISOR))
        val target = requireNotNull(shifts.getById("today"))
        rejected { ward().addPatient(source.copy(id = "new"), "today") }
        assertNull(patients.getById("new"))
        assertEquals(target, shifts.getById("today"))

        seedShift("hospital-destination", java.time.LocalDate.of(2026, 3, 7))
        val destination = requireNotNull(shifts.getById("hospital-destination"))
        val resident = doctor("destination-resident")
        doctors.upsert(resident)
        val importer = VbaCsvImporter(db, shifts, patients, settings, dispatchers)
        val both = Patient(id = "both", name = "شاي مستورد", responsibleResidentId = resident.id,
            responsibleSpecialistId = admin.id, otherNotes = "ملاحظة مستوردة", sortOrder = 1)
        val one = both.copy(id = "one", name = "قهوة مستوردة", responsibleSpecialistId = "foreign-supervisor", sortOrder = 2)
        val neither = both.copy(id = "neither", name = "ماء مستورد", responsibleResidentId = "foreign-resident",
            responsibleSpecialistId = "foreign-supervisor", sortOrder = 3)
        val file = File.createTempFile("hospital_csv_", ".csv", preferences.cacheDir)
        try {
            file.writeText(CsvCodec.encode(destination.copy(id = "foreign-ward"), listOf(both, one, neither)))
            val preview = importer.preview(file)
            val reviewed = preview.newPatients.associateBy(Patient::id)
            assertEquals(resident.id, reviewed.getValue("both").responsibleResidentId)
            assertEquals(admin.id, reviewed.getValue("both").responsibleSpecialistId)
            assertEquals(resident.id, reviewed.getValue("one").responsibleResidentId)
            assertNull(reviewed.getValue("one").responsibleSpecialistId)
            assertNull(reviewed.getValue("neither").responsibleResidentId)
            assertNull(reviewed.getValue("neither").responsibleSpecialistId)
            assertEquals(2, preview.warnings.size)
            assertEquals(3, importer.apply(preview, ImportMode.ADD).inserted)
            assertEquals(reviewed, patients.getForShift(destination.id).associateBy(Patient::id))
            doctors.upsert(resident.copy(clinicalRole = ClinicalRole.SUPERVISOR))
            assertEquals(2, importer.apply(preview, ImportMode.ADD).updated)
            assertNull(patients.getById("both")?.responsibleResidentId)
            assertEquals(admin.id, patients.getById("both")?.responsibleSpecialistId)
            assertEquals(both.otherNotes, patients.getById("both")?.otherNotes)
        } finally {
            file.delete()
        }
    }
}
