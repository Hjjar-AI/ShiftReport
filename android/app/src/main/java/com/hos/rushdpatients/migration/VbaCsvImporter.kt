package com.hos.rushdpatients.migration

import androidx.room.withTransaction
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.data.db.AppDatabase
import com.hos.rushdpatients.data.mapper.DoctorMapper
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.domain.patient.PatientDoctorAssignments
import com.hos.rushdpatients.data.repository.PatientRepository
import com.hos.rushdpatients.data.repository.ShiftRepository
import com.hos.rushdpatients.data.repository.SettingsRepository
import com.hos.rushdpatients.sync.CsvCodec
import com.hos.rushdpatients.util.DispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VbaCsvImporter @Inject constructor(
    private val database: AppDatabase,
    private val shiftRepository: ShiftRepository,
    private val patientRepository: PatientRepository,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider
) {

    /**
     * Analyse a patient CSV without writing anything.
     *
     * A row is considered "unchanged" only when every field the editor can
     * mutate is identical to the stored patient. sortOrder is included so a
     * re-import after a CSV regeneration updates the badge number rather than
     * silently skipping the row.
     */
    suspend fun preview(file: File): VbaImportPreview = withContext(dispatchers.io) {
        val text = file.readText(Charsets.UTF_8)
        val parsed = CsvCodec.decode(text)
        val warnings = mutableListOf<String>()

        if (parsed.patients.isEmpty()) {
            warnings += "الملف لا يحتوي على مرضى"
        }
        if (parsed.shiftId == null) {
            warnings += "لا يوجد معرف للوردية — سيتم إنشاء واحد جديد"
        }

        val existingShift = shiftRepository.getByDate(parsed.shiftDate)
        val existing = existingShift
            ?.let { patientRepository.getForShift(it.id).associateBy(Patient::id) }
            ?: emptyMap()

        val newOnes = mutableListOf<Patient>()
        val updated = mutableListOf<Patient>()
        val unchanged = mutableListOf<Patient>()

        val doctors = activeDoctors()
        parsed.patients.forEach { source ->
            val p = PatientDoctorAssignments.keepEligible(source, doctors)
            val cleared = listOfNotNull(
                "المقيم المسؤول".takeIf { source.responsibleResidentId != p.responsibleResidentId },
                "المشرف المسؤول".takeIf { source.responsibleSpecialistId != p.responsibleSpecialistId }
            )
            if (cleared.isNotEmpty()) {
                warnings += "${p.displayName} · سيبقى بلا ${cleared.joinToString(" و")}"
            }
            val current = existing[p.id]
            when {
                current == null -> newOnes += p
                current.copy(updatedAt = p.updatedAt, deletedAt = p.deletedAt) == p -> unchanged += p
                else -> updated += p
            }
        }

        VbaImportPreview(
            fileName = file.name,
            shiftDate = parsed.shiftDate,
            doctors = parsed.doctorIds,
            newPatients = newOnes,
            updatedPatients = updated,
            unchangedPatients = unchanged,
            warnings = warnings,
            sourcePatients = parsed.patients
        )
    }

    /**
     * Apply the previewed import. Upserts by external id.
     */
    suspend fun apply(
        preview: VbaImportPreview,
        mode: ImportMode = ImportMode.REPLACE
    ): ImportResult = withContext(dispatchers.io) {
        database.withTransaction {
            val shift = shiftRepository.getOrCreateForDate(preview.shiftDate)
            val doctors = activeDoctors()
            val incoming = preview.sourcePatients.map { PatientDoctorAssignments.keepEligible(it, doctors) }
            val retainedIds = incoming.map(Patient::id)
            val retainedIdSet = retainedIds.toSet()
            val existing = patientRepository.getForShift(shift.id).associateBy(Patient::id)
            val toUpsert = incoming.filter { patient ->
                val current = existing[patient.id]
                current?.copy(updatedAt = patient.updatedAt, deletedAt = patient.deletedAt) != patient
            }
            val inserted = toUpsert.count { it.id !in existing }
            val conflicting = retainedIds.firstOrNull { patientId ->
                patientRepository.getShiftId(patientId)?.let { ownerId -> ownerId != shift.id } == true
            }
            require(conflicting == null) {
                "معرّف المريض $conflicting مستخدم في مناوبة أخرى"
            }
            val removedCount = if (mode == ImportMode.REPLACE) {
                existing.keys.count { it !in retainedIdSet }
            } else {
                0
            }
            if (mode == ImportMode.REPLACE) {
                patientRepository.softDeleteMissingFromShift(shift.id, retainedIds)
            }
            if (toUpsert.isNotEmpty()) {
                // Upsert intentionally implements last-write-wins for matching patient IDs.
                patientRepository.upsertAll(toUpsert, shift.id)
            }
            // The file date is retained metadata. Even an unchanged import must
            // select its ward so the reviewed patients appear on returning home.
            shiftRepository.selectCurrent(shift.id)
            settingsRepository.putBoolean(AppConstants.SETTING_PATIENTS_SYNC_PENDING, true)
            ImportResult(
                shiftId = shift.id,
                inserted = inserted,
                updated = toUpsert.size - inserted,
                skipped = incoming.size - toUpsert.size,
                removed = removedCount,
                mode = mode
            )
        }
    }

    private suspend fun activeDoctors(): Map<String, Doctor> =
        database.doctorDao().getAll().map(DoctorMapper::fromEntity).associateBy(Doctor::id)

    data class ImportResult(
        val shiftId: String,
        val inserted: Int,
        val updated: Int,
        val skipped: Int,
        val removed: Int,
        val mode: ImportMode
    )
}
