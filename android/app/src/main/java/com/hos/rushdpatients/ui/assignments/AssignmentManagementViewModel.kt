package com.hos.rushdpatients.ui.assignments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hos.rushdpatients.R
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.repository.DoctorMutationRepository
import com.hos.rushdpatients.data.repository.DoctorRepository
import com.hos.rushdpatients.data.repository.PatientAssignmentRepository
import com.hos.rushdpatients.data.repository.PatientRepository
import com.hos.rushdpatients.data.repository.SettingsRepository
import com.hos.rushdpatients.domain.auth.AdminAuthorizer
import com.hos.rushdpatients.sync.DoctorsRegistryCodec
import com.hos.rushdpatients.sync.PatientPublicationStatus
import com.hos.rushdpatients.sync.SyncService
import com.hos.rushdpatients.ui.components.UiStrings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class AssignmentKind(
    val title: Int, val unassigned: Int, val exportTitle: Int, val exportHelp: Int, val exportPreview: Int
) {
    PATIENTS(R.string.assignment_manage_patients, R.string.assignment_no_supervisor,
        R.string.assignments_export_title, R.string.assignments_export_help, R.string.assignments_export_preview),
    RESIDENTS(R.string.assignment_manage_residents, R.string.ui_team_management_dialog_001,
        R.string.resident_assignments_export_title, R.string.resident_assignments_export_help,
        R.string.resident_assignments_export_preview)
}

internal data class AssignmentMember(val id: String, val name: String, val supervisorId: String?)

internal data class AssignmentPageData(val doctors: List<Doctor>, val members: List<AssignmentMember>) {
    val supervisors get() = doctors.filter { !it.isDeleted && it.clinicalRole.canBeSupervisor() }
        .sortedBy(Doctor::fullName)
}

internal fun residentAssignmentMembers(doctors: List<Doctor>): List<AssignmentMember> =
    doctors.filter { !it.isDeleted && it.clinicalRole.canBeResident() }
        .map { AssignmentMember(it.id, it.fullName, it.teamSupervisorId) }

internal class AssignmentDraft {
    var moves by mutableStateOf<Map<String, String?>>(emptyMap())
        private set
    var saving by mutableStateOf(false)
    var issue by mutableStateOf<String?>(null)

    fun move(member: AssignmentMember, target: String?) {
        moves = if (target == member.supervisorId) moves - member.id else moves + (member.id to target)
        issue = null
    }

    fun clear() {
        moves = emptyMap()
        issue = null
    }
}

@HiltViewModel
internal class AssignmentManagementViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val doctors: DoctorRepository,
    patients: PatientRepository,
    private val assignments: PatientAssignmentRepository,
    private val doctorMutations: DoctorMutationRepository,
    private val authorizer: AdminAuthorizer,
    private val sync: SyncService,
    settings: SettingsRepository,
    patientPublication: PatientPublicationStatus,
    text: UiStrings
) : ViewModel() {
    private val shiftId = savedState.get<String>("shiftId")
    internal val kind = if (shiftId == null) AssignmentKind.RESIDENTS else AssignmentKind.PATIENTS
    internal val draft = AssignmentDraft()
    internal val publication = AssignmentPublication(viewModelScope, text)
    internal val hasPendingPublication = (if (shiftId != null) {
        patientPublication.observeWorkflow(shiftId).map { it.selected?.pending == true }
    } else {
        combine(doctors.observeAll(), settings.observe(AppConstants.SETTING_DOCTORS_SYNC_PENDING),
            settings.observe(AppConstants.SETTING_DOCTORS_BASE_REGISTRY)) { _, _, _ ->
            doctors.hasPendingSharedChanges()
        }
    }).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    internal val data: StateFlow<AssignmentPageData?> = combine(
        doctors.observeAll(),
        shiftId?.let(patients::observeForShift) ?: flowOf(emptyList())
    ) { registry, ward ->
        val members = if (shiftId == null) residentAssignmentMembers(registry) else
            ward.map { AssignmentMember(it.id, it.displayName, it.responsibleSpecialistId) }
        AssignmentPageData(registry, members)
    }.catch { error ->
        if (error is CancellationException) throw error
        draft.issue = error.message ?: "تعذر تحميل التوزيع"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(expectedDoctors: List<Doctor>, moves: Map<String, String?>) {
        if (draft.saving || publication.busy || publication.review != null || moves.isEmpty()) return
        draft.saving = true
        draft.issue = null
        viewModelScope.launch {
            try {
                if (shiftId == null) doctorMutations.updateTeams(expectedDoctors, moves)
                else assignments.updateSupervisors(shiftId, moves)
                draft.clear()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                draft.issue = error.message ?: "تعذر حفظ التوزيع"
                return@launch
            } finally {
                draft.saving = false
            }
            reviewPublication()
        }
    }

    fun reviewPublication() {
        if (draft.saving || draft.moves.isNotEmpty()) return
        publication.prepare {
            authorizer.requireAdmin()
            if (shiftId != null) {
                val reviewed = sync.prepareCsvPublication(shiftId)
                AssignmentPublicationReview.Ward(reviewed.text) {
                    authorizer.requireAdmin()
                    val uploaded = sync.uploadReviewedCsv(reviewed).getOrThrow()
                    if (uploaded.localBookkeepingFailed) R.string.sync_publication_bookkeeping_warning
                    else R.string.sync_publication_complete
                }
            } else {
                val registry = doctors.getAll()
                val summary = doctors.pendingSharedChangesSummary()?.message
                AssignmentPublicationReview.Registry(registry, summary) {
                    val reviewed = withContext(Dispatchers.IO) { DoctorsRegistryCodec.encode(registry.sortedBy(Doctor::id)) }
                    sync.uploadDoctors(reviewed).getOrThrow()
                    R.string.ui_doctors_view_model_010
                }
            }
        }
    }
}
