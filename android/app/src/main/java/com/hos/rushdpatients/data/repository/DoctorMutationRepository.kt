package com.hos.rushdpatients.data.repository

import com.hos.rushdpatients.data.model.DoctorOptions
import androidx.room.withTransaction
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.data.db.AppDatabase
import com.hos.rushdpatients.data.model.ClinicalRole
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.domain.auth.AdminAuthorizer
import com.hos.rushdpatients.domain.auth.PasswordHasher
import com.hos.rushdpatients.domain.doctor.DoctorImportPlan
import com.hos.rushdpatients.domain.doctor.DoctorEditInput
import com.hos.rushdpatients.domain.doctor.DoctorNaming
import com.hos.rushdpatients.domain.doctor.DoctorTeams
import com.hos.rushdpatients.domain.doctor.DoctorValidationResult
import com.hos.rushdpatients.domain.doctor.DoctorValidator
import com.hos.rushdpatients.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Administrative doctor edits commit with live authorization, stale-row checks, pending state and audit. */
@Singleton
class DoctorMutationRepository @Inject constructor(
    private val database: AppDatabase,
    private val doctors: DoctorRepository,
    private val patients: PatientRepository,
    private val authorizer: AdminAuthorizer,
    private val passwordHasher: PasswordHasher,
    private val audit: AuditRepository,
    private val dispatchers: DispatcherProvider
) {
    private fun validate(input: DoctorEditInput) {
        require(DoctorValidator.validate(input.firstName, input.lastName, input.customTitle) is DoctorValidationResult.Valid) {
            "بيانات الاسم أو اللقب غير صحيحة"
        }
        require(input.telegramId == null || input.telegramId > 0) { "معرّف تليجرام غير صالح" }
        require(input.pin == null || input.pin.all(Char::isDigit) &&
            input.pin.length in AppConstants.PIN_MIN_LENGTH..AppConstants.PIN_MAX_LENGTH) {
            "الرقم السري يجب أن يكون من 4 إلى 8 أرقام"
        }
    }

    private suspend fun requireUnique(doctor: Doctor) {
        val all = doctors.getAll()
        DoctorTeams.validate(all.filterNot { it.id == doctor.id } + doctor)
        require(all.none { it.id != doctor.id && it.fullName.equals(doctor.fullName, ignoreCase = true) }) {
            "الاسم موجود مسبقاً"
        }
        require(doctor.telegramId == null || all.none { it.id != doctor.id && it.telegramId == doctor.telegramId }) {
            "حساب تليجرام مرتبط بمستخدم آخر"
        }
    }

    private suspend fun requireCurrent(expected: Doctor): Doctor {
        val current = doctors.getById(expected.id)
        if (current == null || current.isDeleted || current != expected) throw StaleDoctorEditException()
        return current
    }

    suspend fun add(input: DoctorEditInput) = withContext(dispatchers.io) {
        validate(input)
        val pin = requireNotNull(input.pin) { "الرقم السري مطلوب للطبيب الجديد" }
        val pinHash = passwordHasher.hash(pin)
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val unnamed = input.firstName.isBlank() && input.lastName.isBlank()
            val generatedId = if (unnamed) java.util.UUID.randomUUID().toString() else null
            val name = DoctorNaming.formatName(input.firstName, input.lastName, generatedId)
            val doctor = DoctorTeams.assign(Doctor(
                id = generatedId ?: DoctorNaming.stableId(name), fullName = name,
                firstName = input.firstName.trim(), lastName = input.lastName.trim(),
                gender = input.gender, clinicalRole = input.clinicalRole,
                telegramId = input.telegramId, customTitle = input.customTitle?.takeIf { it.isNotBlank() },
                extraOptions = DoctorOptions.from(DoctorOptions.from(emptySet()).withPinHash(pinHash)).withShortName(input.shortName)
            ), input.teamSupervisorId.takeIf { input.clinicalRole == ClinicalRole.RESIDENT })
            require(doctors.getById(doctor.id) == null) {
                "يوجد سجل سابق لهذا الطبيب؛ لا يمكن استبداله بإضافة جديدة"
            }
            require(doctors.count() < AppConstants.MAX_DOCTORS) { "تم الوصول إلى الحد الأقصى لعدد الأطباء" }
            requireUnique(doctor)
            doctors.upsert(doctor)
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTOR_ADDED, doctor.fullName)
        }
    }

    suspend fun edit(expected: Doctor, input: DoctorEditInput) = withContext(dispatchers.io) {
        validate(input)
        val pinHash = input.pin?.let(passwordHasher::hash)
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val current = requireCurrent(expected)
            require(current.telegramId == input.telegramId || !current.isPermanentAdmin) {
                "لتغيير هوية المدير الدائم استخدم نقل الإدارة الدائمة"
            }
            require((pinHash == null && current.telegramId == input.telegramId) ||
                actor.id == current.id || actor.isPermanentAdmin ||
                !current.isPermanentAdmin && actor.rank > current.rank) {
                "لا يمكنك تغيير هوية أو رقم سري لمدير أعلى رتبة"
            }
            require(current.clinicalRole == input.clinicalRole || patients.countActiveReferencesToDoctor(current.id) == 0) {
                "أعد إسناد المرضى قبل تغيير التصنيف السريري للطبيب"
            }
            val updated = DoctorTeams.assign(current.copy(
                fullName = DoctorNaming.formatName(input.firstName, input.lastName, current.id),
                firstName = input.firstName.trim(), lastName = input.lastName.trim(),
                gender = input.gender, clinicalRole = input.clinicalRole,
                supervisorGroupChatId = current.supervisorGroupChatId.takeIf { input.clinicalRole == ClinicalRole.SUPERVISOR },
                telegramId = input.telegramId,
                customTitle = input.customTitle?.takeIf { it.isNotBlank() },
                extraOptions = DoctorOptions.from(if (pinHash == null) current.extraOptions else
                    current.options.withPinHash(pinHash)).withSupervisorTopic(
                        current.supervisorTopicId.takeIf { input.clinicalRole == ClinicalRole.SUPERVISOR })
                    .let { DoctorOptions.from(it) }.withShortName(input.shortName)
            ), input.teamSupervisorId.takeIf { input.clinicalRole == ClinicalRole.RESIDENT })
            requireUnique(updated)
            doctors.upsert(updated)
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTOR_EDITED, updated.fullName)
        }
    }

    suspend fun updateTeams(expected: List<Doctor>, assignments: Map<String, String?>) = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val current = doctors.getAll()
            require(current.associateBy { it.id } == expected.associateBy { it.id }) {
                "تغير سجل الأطباء؛ أعد فتح إدارة الفرق وراجع التغييرات"
            }
            require(assignments.isNotEmpty() && assignments.keys.all { id ->
                current.any { it.id == id && it.clinicalRole == ClinicalRole.RESIDENT }
            }) { "اختر مقيمين نشطين فقط" }
            val proposed = current.map { doctor ->
                if (doctor.id in assignments) DoctorTeams.assign(doctor, assignments[doctor.id]) else doctor
            }
            DoctorTeams.validate(proposed)
            val changed = proposed.filter { next -> next != current.first { it.id == next.id } }
            require(changed.isNotEmpty()) { "لا توجد تغييرات في الفرق" }
            doctors.upsertAll(changed)
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTOR_EDITED, "teams:${changed.size}")
        }
    }

    suspend fun prepareImport(imported: List<Doctor>, hasShortNamesColumn: Boolean = true): DoctorImportPlan = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val existing = doctors.getAllIncludingDeleted()
            val merged = mergeImport(imported, existing, actor, hasShortNamesColumn)
            DoctorImportPlan(imported.toList(), existing.toList(), actor.id, merged, hasShortNamesColumn)
        }
    }

    suspend fun importRegistry(plan: DoctorImportPlan): Int = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val existing = doctors.getAllIncludingDeleted()
            if (actor.id != plan.actorId || existing.associateBy { it.id } != plan.expectedRegistry.associateBy { it.id }) {
                throw StaleDoctorImportException()
            }
            val merged = mergeImport(plan.imported, existing, actor, plan.hasShortNamesColumn)
            if (merged != plan.reviewedChanges) throw StaleDoctorImportException()
            doctors.upsertAll(merged)
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTORS_IMPORTED, "import_csv:${merged.size}")
            merged.size
        }
    }

    private suspend fun mergeImport(imported: List<Doctor>, existing: List<Doctor>, actor: Doctor,
        hasShortNamesColumn: Boolean): List<Doctor> {
        require(imported.isNotEmpty() && imported.size <= AppConstants.MAX_DOCTORS) { "عدد سجلات الاستيراد غير صالح" }
        require(imported.map { it.id }.distinct().size == imported.size) { "معرّفات مستوردة مكررة" }
        imported.forEach {
            com.hos.rushdpatients.domain.report.SupervisorDestination.validate(it)
            require(it.id.isNotBlank() && it.rank >= 0 && (!it.isPermanentAdmin || it.rank > 0)) { "هوية أو صلاحية مستوردة غير صالحة" }
            require(DoctorValidator.validate(it.firstName, it.lastName, it.customTitle) is DoctorValidationResult.Valid) { "اسم أو لقب مستورد غير صالح" }
            require(it.supervisorGroupChatId == null ||
                it.clinicalRole == ClinicalRole.SUPERVISOR && it.supervisorGroupChatId < 0) { "مجموعة مشرف مستوردة غير صالحة" }
        }
        val matched = imported.map { incoming ->
            val matches = existing.filter { candidate ->
                candidate.id == incoming.id ||
                    (incoming.telegramId != null && candidate.telegramId == incoming.telegramId) ||
                    candidate.fullName.equals(incoming.fullName, ignoreCase = true)
            }
            require(matches.map { it.id }.distinct().size <= 1) {
                "بيانات ${incoming.fullName} تطابق أكثر من طبيب محلي"
            }
            val local = matches.singleOrNull()
            val localSecrets = DoctorOptions.from(local?.extraOptions.orEmpty()).localIdentity(includePin = local?.telegramId == incoming.telegramId)
            var result = incoming.copy(
                id = local?.id ?: incoming.id,
                extraOptions = DoctorOptions.from(incoming.options.portable + localSecrets)
                    .withShortName(if (hasShortNamesColumn) incoming.shortName else local?.shortName),
                // A portable file may be old; importing it must not delete a
                // currently active local clinician implicitly.
                deletedAt = if (local != null && !local.isDeleted) null else incoming.deletedAt
            )
            if (local != null && (local.isPermanentAdmin || local.id == actor.id)) {
                result = result.copy(
                    rank = local.rank,
                    isPermanentAdmin = local.isPermanentAdmin,
                    deletedAt = null
                )
            }
            if (local != null && !local.isDeleted) {
                require(local.clinicalRole == result.clinicalRole ||
                    patients.countActiveReferencesToDoctor(local.id) == 0) {
                    "أعد إسناد المرضى قبل تغيير التصنيف السريري للطبيب ${local.fullName}"
                }
            }
            require(!result.isPermanentAdmin || local?.isPermanentAdmin == true && !local.isDeleted) {
                "لا يمنح الاستيراد إدارة دائمة جديدة؛ استخدم نقل الإدارة الدائمة"
            }
            val permissionChanged = local?.rank != result.rank ||
                local.isPermanentAdmin != result.isPermanentAdmin
            if (permissionChanged && !actor.isPermanentAdmin) {
                require(local?.isPermanentAdmin != true && (local?.rank ?: 0) < actor.rank &&
                    !result.isPermanentAdmin && result.rank < actor.rank) {
                    "لا يمكن للاستيراد تغيير صلاحيات مدير أعلى رتبة أو منح صلاحية أعلى من المنفذ"
                }
            }
            if (local != null && local.telegramId != result.telegramId) {
                require(!local.isPermanentAdmin) { "لتغيير هوية المدير الدائم استخدم نقل الإدارة الدائمة" }
                require(actor.id == local.id || actor.isPermanentAdmin || actor.rank > local.rank) {
                    "لا يمكن للاستيراد تغيير هوية مدير أعلى رتبة"
                }
            }
            val telegramId = result.telegramId
            require(telegramId == null || telegramId > 0) { "معرّف تليجرام غير صالح" }
            result
        }
        val merged = DoctorTeams.remap(matched, imported.zip(matched).associate { (source, target) -> source.id to target.id })
        require(merged.map { it.id }.distinct().size == merged.size) {
            "تطابق أكثر من صف مستورد مع الطبيب المحلي نفسه"
        }
        val finalById = existing.associateBy { it.id }.toMutableMap().apply {
            merged.forEach { put(it.id, it) }
        }
        require(finalById.values.count { !it.isDeleted } <= AppConstants.MAX_DOCTORS) {
            "سيؤدي الاستيراد إلى تجاوز الحد الأقصى لعدد الأطباء"
        }
        val finalActive = finalById.values.filterNot { it.isDeleted }
        DoctorTeams.validate(finalActive)
        require(finalActive.map { it.fullName.lowercase() }.distinct().size == finalActive.size) {
            "سيؤدي الاستيراد إلى تكرار اسم طبيب محلي"
        }
        val finalTelegramIds = finalActive.mapNotNull { it.telegramId }
        require(finalTelegramIds.distinct().size == finalTelegramIds.size) {
            "سيؤدي الاستيراد إلى تكرار معرّف تليجرام"
        }
        val finalAdminRanks = finalActive.filter { it.rank > 0 }.map { it.rank }
        require(finalAdminRanks.distinct().size == finalAdminRanks.size) {
            "سيؤدي الاستيراد إلى تكرار رتبة مدير"
        }
        return merged
    }

    suspend fun promote(expected: Doctor, customTitle: String?, expectedActorId: String?): Doctor = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            require(actor.id == expectedActorId) { "هوية المنفذ غير متطابقة" }
            val current = requireCurrent(expected)
            if (current.isAdmin) return@withTransaction current
            val title = customTitle?.takeIf { it.isNotBlank() } ?: DoctorNaming.defaultAdminTitle(current)
            require(DoctorValidator.validate(current.firstName, current.lastName, title) is DoctorValidationResult.Valid) { "اللقب غير صالح" }
            val updated = doctors.promoteToAdmin(current.id, title) ?: error("فشل رفع الصلاحية")
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_ADMIN_PROMOTED,
                "target=${current.fullName} rank=${updated.rank}")
            updated
        }
    }

    suspend fun demote(expected: Doctor, expectedActorId: String?): Doctor = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            require(actor.id == expectedActorId) { "هوية المنفذ غير متطابقة" }
            val current = requireCurrent(expected)
            require(!current.isPermanentAdmin) { "لا يمكن إزالة مدير دائم" }
            require(actor.isPermanentAdmin || actor.rank > current.rank) { "لا يمكنك إزالة مدير أعلى رتبة" }
            if (!current.isAdmin) return@withTransaction current
            val updated = doctors.demoteFromAdmin(current.id) ?: error("فشل إزالة الصلاحية")
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_ADMIN_DEMOTED, "target=${current.fullName}")
            updated
        }
    }

    suspend fun setSupervisorGroup(expected: Doctor, chatId: Long?, topicId: Long? = expected.supervisorTopicId) = withContext(dispatchers.io) {
        require(chatId == null || chatId < 0) { "معرف مجموعة تليجرام يجب أن يكون رقماً سالباً" }
        require(topicId == null || topicId > 0) { "معرّف الموضوع يجب أن يكون عدداً موجباً" }
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val current = requireCurrent(expected)
            require(current.clinicalRole == ClinicalRole.SUPERVISOR) { "يمكن ربط مجموعة بالمشرفين فقط" }
            doctors.upsert(current.copy(supervisorGroupChatId = chatId,
                extraOptions = current.options.withSupervisorTopic(topicId)))
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTOR_EDITED,
                "supervisor_destination:${current.id}")
        }
    }

    suspend fun delete(expected: Doctor) = withContext(dispatchers.io) {
        database.withTransaction {
            val actor = authorizer.requireAdmin()
            val current = requireCurrent(expected)
            require(!current.isAdmin) { "أزل صلاحية المدير قبل حذف الطبيب" }
            DoctorTeams.validate(doctors.getAll().filterNot { it.id == current.id })
            val previousShift = doctors.removeCurrentShiftAssignment(current.id)
            // A clinical/team/authority failure rolls back roster removal with the deletion.
            doctors.requireNoClinicalReferences(current.id)
            doctors.softDelete(current.id)
            previousShift?.let { shift ->
                audit.record(actor.id, actor.fullName, "shift_doctors_edited", shift.id,
                    beforeValue = shift.doctorIds.joinToString(","),
                    afterValue = shift.doctorIds.filterNot { it == current.id }.joinToString(","))
            }
            audit.record(actor.id, actor.fullName, AppConstants.AUDIT_DOCTOR_DELETED, current.fullName)
        }
    }
}

class StaleDoctorEditException : IllegalStateException(
    "تغيّر سجل الطبيب منذ فتحه. المسودة لم تُحفظ؛ راجع أحدث نسخة قبل المحاولة مجدداً."
)

class StaleDoctorImportException : IllegalStateException(
    "تغيّر سجل الأطباء أو المستخدم منذ معاينة الاستيراد. لم يُحفظ الاستيراد؛ اختر الملف وراجع المعاينة من جديد."
)
