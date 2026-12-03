package com.hos.rushdpatients.ui.doctors

import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppAlertDialog
import com.hos.rushdpatients.ui.components.AppChoiceChips
import com.hos.rushdpatients.ui.components.UiStrings

import com.hos.rushdpatients.ui.components.uiLabel

import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import com.hos.rushdpatients.ui.components.ConfirmDialog
import com.hos.rushdpatients.ui.components.AppSectionHeader
import com.hos.rushdpatients.ui.components.appDialogBody
import com.hos.rushdpatients.ui.ward.DoctorDropdown
import com.hos.rushdpatients.ui.components.UiAction
import com.hos.rushdpatients.ui.components.AppDialogDismissAction
import com.hos.rushdpatients.ui.components.AppDialogConfirmAction
import com.hos.rushdpatients.ui.components.AppDialogHeader
import androidx.compose.runtime.CompositionLocalProvider
import com.hos.rushdpatients.ui.components.LocalFieldEnabled
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.components.AppTextField
import com.hos.rushdpatients.ui.components.AppTextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Modifier
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.ClinicalRole
import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.util.ArabicNumbers
import com.hos.rushdpatients.ui.ward.StaleEditReviewDialog
import com.hos.rushdpatients.domain.doctor.DoctorEditInput
import com.hos.rushdpatients.ui.components.PinField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditDoctorDialog(
    existing: Doctor?,
    onConfirm: (Doctor?, DoctorEditInput, (Doctor?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean = false,
    doctors: List<Doctor> = emptyList(),
    operationIssue: String? = null
) {
    val uiText = rememberUiStrings()
    var baseline by remember(existing?.id) { mutableStateOf(existing) }
    var rejectedInput by remember(existing?.id) { mutableStateOf<DoctorEditInput?>(null) }
    var rejectedBaseline by remember(existing?.id) { mutableStateOf<Doctor?>(null) }
    var latest by remember(existing?.id) { mutableStateOf<Doctor?>(null) }
    var reviewing by remember(existing?.id) { mutableStateOf(false) }
    var telegramIdError by remember(existing?.id) { mutableStateOf(false) }
    var firstName by remember(existing?.id) { mutableStateOf(existing?.firstName ?: "") }
    var lastName by remember(existing?.id) { mutableStateOf(existing?.lastName ?: "") }
    var shortName by remember(existing?.id) { mutableStateOf(existing?.shortName.orEmpty()) }
    var gender by remember(existing?.id) { mutableStateOf(existing?.gender ?: Gender.MALE) }
    var clinicalRole by remember(existing?.id) { mutableStateOf(existing?.clinicalRole ?: ClinicalRole.RESIDENT) }
    var teamSupervisorId by remember(existing?.id) { mutableStateOf(existing?.teamSupervisorId) }
    var pin by remember(existing?.id) { mutableStateOf("") }
    var telegramIdText by remember(existing?.id) { mutableStateOf(existing?.telegramId?.toString() ?: "") }

    var confirmDiscard by remember { mutableStateOf(false) }
    val dirty = firstName != baseline?.firstName.orEmpty() || lastName != baseline?.lastName.orEmpty() ||
        gender != (baseline?.gender ?: Gender.MALE) || clinicalRole != (baseline?.clinicalRole ?: ClinicalRole.RESIDENT) ||
        shortName != baseline?.shortName.orEmpty() || teamSupervisorId != baseline?.teamSupervisorId || pin.isNotEmpty() ||
        telegramIdText != baseline?.telegramId?.toString().orEmpty()
    val requestDismiss: () -> Unit = { if (!saving) { if (dirty) confirmDiscard = true else onDismiss() } }

    fun restore(input: DoctorEditInput) {
        firstName = input.firstName
        lastName = input.lastName
        shortName = input.shortName.orEmpty()
        gender = input.gender
        clinicalRole = input.clinicalRole
        teamSupervisorId = input.teamSupervisorId
        pin = input.pin.orEmpty()
        telegramIdText = input.telegramId?.toString().orEmpty()
        telegramIdError = false
    }
    CompositionLocalProvider(LocalFieldEnabled provides !saving) {
        if (!reviewing && !confirmDiscard) AppAlertDialog(
            onDismissRequest = requestDismiss,
            title = { AppDialogHeader(if (existing == null) uiText(R.string.ui_add_edit_doctor_dialog_001) else uiText(R.string.ui_add_edit_doctor_dialog_002)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth().appDialogBody()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.medium)
                ) {
                    operationIssue?.let {
                        com.hos.rushdpatients.ui.components.AppNotice(it,
                            kind = com.hos.rushdpatients.ui.components.NoticeKind.ERROR)
                    }
                    if (rejectedInput != null) {
                        AppTextButton(onClick = { reviewing = true }, enabled = !saving) {
                            AppText(uiText(R.string.ui_edit_patient_dialog_004))
                        }
                    }
                    AppSectionHeader(title = uiText(R.string.ui_patient_demographic_fields_005))
                    AppTextField(
                        value = firstName,
                        onValueChange = { firstName = it },
                        label = { AppText(uiText(R.string.ui_add_edit_doctor_dialog_003)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppTextField(
                        value = lastName,
                        onValueChange = { lastName = it },
                        label = { AppText(uiText(R.string.ui_add_edit_doctor_dialog_004)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppTextField(
                        value = shortName,
                        onValueChange = { shortName = it },
                        label = { AppText(uiText(R.string.doctor_short_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppChoiceChips(options = listOf(Gender.MALE, Gender.FEMALE), selected = gender,
                        onSelect = { gender = it }, enabled = !saving,
                        label = { uiText(if (it == Gender.MALE) R.string.ui_male else R.string.ui_female) })
                    AppSectionHeader(title = uiText(R.string.ui_add_edit_doctor_dialog_006))
                    AppChoiceChips(options = ClinicalRole.entries.toList(), selected = clinicalRole,
                        onSelect = { clinicalRole = it }, enabled = !saving, label = { it.uiLabel(uiText) })
                    if (clinicalRole == ClinicalRole.RESIDENT) {
                        DoctorDropdown(label = uiText(R.string.ui_add_edit_doctor_dialog_007), undefinedLabel = uiText(R.string.ui_team_management_dialog_001),
                            selectedId = teamSupervisorId,
                            doctors = doctors.filter { !it.isDeleted && it.clinicalRole == ClinicalRole.SUPERVISOR && it.id != existing?.id },
                            onSelected = { teamSupervisorId = it }, enabled = !saving,
                            supportingText = uiText(R.string.ui_add_edit_doctor_dialog_008))
                    }
                    AppSectionHeader(title = uiText(R.string.ui_add_edit_doctor_dialog_009))
                    AppText(uiText(R.string.ui_add_edit_doctor_dialog_010))
                    PinField(
                        imeAction = ImeAction.Next,
                        value = pin,
                        onValueChange = { pin = it },
                        label = if (existing == null) uiText(R.string.ui_set_pin_screen_003)
                        else uiText(R.string.ui_add_edit_doctor_dialog_011)
                    )
                    AppTextField(
                        value = telegramIdText,
                        onValueChange = { telegramIdText = it; telegramIdError = false },
                        label = { AppText(uiText(R.string.ui_add_edit_doctor_dialog_012)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                        isError = telegramIdError,
                        errorMessage = uiText(R.string.ui_add_edit_doctor_dialog_013),
                        supportingText = { if (telegramIdError) AppText(uiText(R.string.ui_add_edit_doctor_dialog_013)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                AppDialogConfirmAction(text = UiAction.SAVE.label(uiText), loading = saving,
                    enabled = !saving,
                    onClick = {
                        val telegramId = ArabicNumbers.parseLongOrNull(telegramIdText)
                        if (telegramIdText.isNotBlank() && (telegramId == null || telegramId <= 0)) {
                            telegramIdError = true
                            return@AppDialogConfirmAction
                        }
                        val input = DoctorEditInput(
                            firstName, lastName, gender, clinicalRole,
                            pin.takeIf { it.isNotBlank() }, baseline?.customTitle, telegramId,
                            teamSupervisorId.takeIf { clinicalRole == ClinicalRole.RESIDENT }, shortName
                        )
                        val expected = baseline
                        onConfirm(expected, input) { saved ->
                            rejectedInput = input
                            rejectedBaseline = expected
                            latest = saved
                            reviewing = true
                        }
                    },
                    modifier = Modifier.padding(horizontal = UiSpacing.tiny)
                )
            },
            dismissButton = {
                AppDialogDismissAction(onClick = requestDismiss, enabled = !saving)
            }
        )

    }
    if (confirmDiscard) ConfirmDialog(title = uiText(R.string.ui_patient_form_dialog_039),
        message = uiText(R.string.ui_add_edit_doctor_dialog_014),
        confirmText = uiText(R.string.ui_patient_task_editor_029), dismissText = uiText(R.string.ui_patient_task_editor_030), destructive = true,
        onConfirm = { confirmDiscard = false; onDismiss() }, onDismiss = { confirmDiscard = false })
    if (reviewing) {
        val draft = rejectedInput ?: return
        val saved = latest
        val differences = saved?.let {
            val savedInput = doctorInput(it)
            fun supervisorLabel(id: String?): String = if (id == null) {
                uiText(R.string.ui_team_management_dialog_001)
            } else {
                doctors.firstOrNull { doctor ->
                    doctor.id == id && !doctor.isDeleted && doctor.clinicalRole == ClinicalRole.SUPERVISOR
                }?.fullName ?: uiText(R.string.doctor_supervisor_unavailable)
            }
            val draftValues = listOf(draft.firstName, draft.lastName,
                if (draft.gender == Gender.MALE) uiText(R.string.ui_male) else uiText(R.string.ui_female), draft.clinicalRole.uiLabel(uiText),
                draft.telegramId?.toString().orEmpty())
            val savedValues = listOf(savedInput.firstName, savedInput.lastName,
                if (savedInput.gender == Gender.MALE) uiText(R.string.ui_male) else uiText(R.string.ui_female), savedInput.clinicalRole.uiLabel(uiText),
                savedInput.telegramId?.toString().orEmpty())
            val labels = listOf(uiText(R.string.ui_add_edit_doctor_dialog_003), uiText(R.string.ui_add_edit_doctor_dialog_004), uiText(R.string.ui_patient_demographic_fields_010), uiText(R.string.ui_add_edit_doctor_dialog_015), uiText(R.string.ui_add_edit_doctor_dialog_017))
            buildList {
                labels.indices.forEach { index ->
                    if (draftValues[index] != savedValues[index]) add(Triple(labels[index], draftValues[index], savedValues[index]))
                }
                if (draft.shortName.orEmpty() != savedInput.shortName.orEmpty()) {
                    add(Triple(uiText(R.string.doctor_short_name), draft.shortName.orEmpty(), savedInput.shortName.orEmpty()))
                }
                if (draft.teamSupervisorId != savedInput.teamSupervisorId) {
                    val draftSupervisor = supervisorLabel(draft.teamSupervisorId)
                    val savedSupervisor = supervisorLabel(savedInput.teamSupervisorId)
                    val label = if (draftSupervisor == savedSupervisor) R.string.doctor_supervisor_assignment_changed
                        else R.string.ui_add_edit_doctor_dialog_007
                    add(Triple(uiText(label), draftSupervisor, savedSupervisor))
                }
                val previous = rejectedBaseline
                if (previous?.rank != it.rank || previous.isPermanentAdmin != it.isPermanentAdmin) {
                    add(Triple(uiText(R.string.ui_add_edit_doctor_dialog_018), doctorPermissionLabel(uiText, previous), doctorPermissionLabel(uiText, it)))
                }
                if (draft.pin != null) add(Triple(uiText(R.string.ui_local_pin_login_screen_003), uiText(R.string.ui_add_edit_doctor_dialog_019), uiText(R.string.ui_add_edit_doctor_dialog_020)))
            }
        }.orEmpty()
        StaleEditReviewDialog(
            differences = differences,
            available = saved != null && !saved.isDeleted,
            onKeepDraft = {
                if (saved != null && !saved.isDeleted) {
                    baseline = saved
                    restore(draft)
                    reviewing = false
                }
            },
            onUseSaved = {
                if (saved != null && !saved.isDeleted) {
                    baseline = saved
                    restore(doctorInput(saved))
                    reviewing = false
                }
            },
            onDismiss = { reviewing = false }
        )
    }
}

private fun doctorInput(doctor: Doctor) = DoctorEditInput(
    doctor.firstName, doctor.lastName, doctor.gender, doctor.clinicalRole,
    null, doctor.customTitle, doctor.telegramId, doctor.teamSupervisorId, doctor.shortName
)

private fun doctorPermissionLabel(uiText: UiStrings, doctor: Doctor?): String = when {
    doctor == null -> uiText(R.string.ui_add_edit_doctor_dialog_021)
    doctor.isPermanentAdmin -> uiText(R.string.ui_add_edit_doctor_dialog_022, doctor.rank)
    doctor.isAdmin -> uiText(R.string.ui_add_edit_doctor_dialog_023, doctor.rank)
    else -> uiText(R.string.ui_add_edit_doctor_dialog_024)
}
