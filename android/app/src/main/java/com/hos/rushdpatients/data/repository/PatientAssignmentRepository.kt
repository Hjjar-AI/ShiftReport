package com.hos.rushdpatients.data.repository

import androidx.room.withTransaction
import com.hos.rushdpatients.data.db.AppDatabase
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.domain.auth.AdminAuthorizer
import com.hos.rushdpatients.domain.patient.PatientDoctorAssignments
import com.hos.rushdpatients.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PatientAssignmentRepository @Inject constructor(
    private val database: AppDatabase,
    private val shifts: ShiftRepository,
    private val patients: PatientRepository,
    private val doctors: DoctorRepository,
    private val authorizer: AdminAuthorizer,
    private val dispatchers: DispatcherProvider
) {
    suspend fun updateSupervisors(shiftId: String, assignments: Map<String, String?>) = withContext(dispatchers.io) {
        database.withTransaction {
            authorizer.requireAdmin()
            require(shifts.getLatest()?.id == shiftId) { "قائمة المرضى لم تعد متاحة" }
            val registry = doctors.getAll().associateBy(Doctor::id)
            val current = patients.getForShift(shiftId).associateBy(Patient::id)
            assignments.forEach { (id, supervisorId) ->
                val latest = requireNotNull(current[id]) { "أحد المرضى لم يعد في القائمة الحالية" }
                val updated = latest.copy(responsibleSpecialistId = supervisorId)
                PatientDoctorAssignments.requireValid(updated, registry)
                if (updated != latest) patients.save(updated, shiftId)
            }
        }
    }
}
