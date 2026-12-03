package com.hos.rushdpatients.ui.assignments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.repository.DoctorMutationRepository
import com.hos.rushdpatients.data.repository.DoctorRepository
import com.hos.rushdpatients.data.repository.PatientAssignmentRepository
import com.hos.rushdpatients.data.repository.PatientRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class AssignmentKind(val title: Int, val unassigned: Int) {
    PATIENTS(R.string.assignment_manage_patients, R.string.assignment_no_supervisor),
    RESIDENTS(R.string.assignment_manage_residents, R.string.ui_team_management_dialog_001)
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
    doctors: DoctorRepository,
    patients: PatientRepository,
    private val assignments: PatientAssignmentRepository,
    private val doctorMutations: DoctorMutationRepository
) : ViewModel() {
    private val shiftId = savedState.get<String>("shiftId")
    internal val kind = if (shiftId == null) AssignmentKind.RESIDENTS else AssignmentKind.PATIENTS
    internal val draft = AssignmentDraft()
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
        if (draft.saving || moves.isEmpty()) return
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
            } finally {
                draft.saving = false
            }
        }
    }
}
