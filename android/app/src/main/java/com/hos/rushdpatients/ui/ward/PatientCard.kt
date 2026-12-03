package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.ui.components.statusEdge
import com.hos.rushdpatients.ui.theme.ContainerColors
import com.hos.rushdpatients.ui.theme.UiOpacity
import com.hos.rushdpatients.ui.theme.LocalIsAmoled
import com.hos.rushdpatients.ui.theme.UiShape
import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppMenuItem
import com.hos.rushdpatients.ui.components.AppMenu
import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.AppIconButton
import com.hos.rushdpatients.ui.components.uiLabel

import com.hos.rushdpatients.ui.components.rememberUiStrings

import com.hos.rushdpatients.ui.components.AppChip
import com.hos.rushdpatients.ui.components.ClinicalTextKind
import com.hos.rushdpatients.ui.components.AppClinicalSection
import com.hos.rushdpatients.ui.theme.UiPatientCard
import com.hos.rushdpatients.ui.components.uiDateTime
import com.hos.rushdpatients.ui.components.uiNumber
import com.hos.rushdpatients.ui.theme.UiSize
import com.hos.rushdpatients.ui.components.AppCard
import com.hos.rushdpatients.domain.task.PatientTasks
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.hos.rushdpatients.ui.components.AppDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.uiPlural
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.hos.rushdpatients.data.model.DiagnosisType
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.data.model.PatientBadgePriority
import com.hos.rushdpatients.ui.theme.patientBadgeColors
import com.hos.rushdpatients.ui.theme.UiLayout
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.theme.uiLayoutScale

@Composable
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
fun PatientCard(state: PatientCardState, actions: PatientCardActions, modifier: Modifier = Modifier) {
    val patient = state.patient
    val expanded = state.expanded
    val doctorNames = state.doctorNames
    val readOnly = state.readOnly
    val selected = state.selected
    val recentlyEdited = state.recentlyEdited
    val pinned = state.pinned
    val showViewControls = state.showViewControls
    val showIdentity = state.showIdentity
    val animateExpansion = state.animateExpansion
    val onClick = actions.onOpen
    val onLongClick = actions.onLongPress
    val onEdit = actions.onEdit
    val onDelete = actions.onDelete
    val onCopy = actions.onCopy
    val onPriorityChange = actions.onPriorityChange
    val onPinToggle = actions.onPinToggle
    val onExpandToggle = actions.onExpandToggle
    val uiText = rememberUiStrings()
    val dayLabel = LocalWardDayLabel.current
    val canExpand = patient.initialDiagnosis.isNotBlank() || patient.treatmentPlan.isNotBlank() ||
        patient.followUp.isNotBlank() || patient.otherNotes.isNotBlank() || patient.labText.isNotBlank() || patient.tasks.isNotEmpty() ||
        patient.badges.isNotEmpty() || patient.hasCompanion
    val cardDensity = UiPatientCard.density()
    val sectionGap = cardDensity.sectionGap
    val taskCounts = remember(patient.tasks) { PatientTasks.counts(patient.tasks) }
    val visibleBadges = remember(patient.badges, expanded) {
        if (expanded) patient.badges else patient.badges.filter { it.priority != PatientBadgePriority.LOW }
    }
    val statusEdge = when {
        com.hos.rushdpatients.domain.patient.PatientPredicates.urgent(patient) -> com.hos.rushdpatients.ui.theme.toneAccent(com.hos.rushdpatients.ui.theme.Tone.URGENT)
        patient.badges.any { it.priority == PatientBadgePriority.MEDIUM } -> com.hos.rushdpatients.ui.theme.toneAccent(com.hos.rushdpatients.ui.theme.Tone.WARNING)
        taskCounts.pending > 0 -> com.hos.rushdpatients.ui.theme.toneAccent(com.hos.rushdpatients.ui.theme.Tone.PENDING)
        else -> null
    }
    val residentName = patient.responsibleResidentId?.let(doctorNames::get)
    val supervisorName = patient.responsibleSpecialistId?.let(doctorNames::get)

    val cardColor by animateColorAsState(
        targetValue = if (recentlyEdited) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.lerp(
            MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface,
            if (LocalIsAmoled.current) UiOpacity.amoledLift else 0f),
        animationSpec = tween(com.hos.rushdpatients.ui.theme.LocalUiStyle.current.highlightMillis), label = "patientReturnHighlight"
    )
    val expansionMillis = if (!animateExpansion) 0 else if (expanded)
        com.hos.rushdpatients.ui.theme.LocalUiStyle.current.expandMillis
        else com.hos.rushdpatients.ui.theme.LocalUiStyle.current.collapseMillis
    // Compose 1.5 remembers the initial animateContentSize spec. Read the current
    // duration when each size animation starts, including instant bulk changes.
    val currentExpansionMillis = rememberUpdatedState(expansionMillis)
    val sizeAnimation = remember { PatientCardSizeSpec(currentExpansionMillis) }
    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(UiShape.card)
            .semantics { this.selected = selected }
            .combinedClickable(enabled = showViewControls, role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
                onLongClick = if (readOnly) null else onLongClick),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cardColor),
        border = UiPatientCard.border(selected = selected || recentlyEdited)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusEdge(statusEdge)
                .animateContentSize(sizeAnimation)
                .padding(cardDensity.padding)
                .padding(start = if (statusEdge != null) UiSpacing.small else com.hos.rushdpatients.ui.theme.UiSpace.none),
            verticalArrangement = Arrangement.spacedBy(sectionGap)
        ) {
            if (showIdentity) PatientIdentityHeader(
                patient = patient,
                readOnly = readOnly,
                expanded = expanded,
                pinned = pinned,
                showViewControls = showViewControls,
                canExpand = canExpand, animateExpansion = animateExpansion,
                onExpandToggle = onExpandToggle,
                onPinToggle = onPinToggle,
                onPriorityChange = onPriorityChange,
                onCopy = onCopy,
                onDelete = onDelete
            )

            if (patient.badges.isNotEmpty() || taskCounts.pending > 0) FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.tiny),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)
            ) {
                visibleBadges.forEach { badge ->
                    val badgeColors = patientBadgeColors(badge.priority)
                    AppChip(
                        text = buildString {
                            append(badge.text)
                            badge.priority?.let { append(" • ").append(it.uiLabel(uiText)) }
                        },
                        colors = badgeColors
                    )
                }
                if (!expanded && visibleBadges.size < patient.badges.size) AppChip(
                    uiPlural(R.plurals.patient_badges_more, patient.badges.size - visibleBadges.size),
                    com.hos.rushdpatients.ui.theme.toneColors(com.hos.rushdpatients.ui.theme.Tone.NEUTRAL)
                )
                if (taskCounts.pending > 0) {
                    AppChip(uiPlural(R.plurals.patient_tasks_pending, taskCounts.pending), com.hos.rushdpatients.ui.theme.toneColors(com.hos.rushdpatients.ui.theme.Tone.PENDING))
                }
            }

            if (supervisorName != null || residentName != null) {
                AppText(patientFieldText(listOfNotNull(supervisorName?.let { uiText(R.string.ui_patient_card_022, it) }, residentName?.let { uiText(R.string.ui_patient_card_023, it) })
                    .joinToString(" • ")), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (!expanded) {
                CollapsedDiagnosis(patient)
            } else {
                AppClinicalSection(uiText(R.string.ui_patient_card_024) + " • " + patient.diagnosisType.uiLabel(uiText),
                    patient.initialDiagnosis, emptyText = "")
            }


            // -------- Expanded detail --------
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(sectionGap)) {
                    AppDivider()
                    SingleColumnDetail(patient = patient, spacing = sectionGap)
                    if (patient.tasks.isNotEmpty()) AppClinicalSection(uiText(R.string.ui_tasks),
                        PatientTasks.summary(patient.tasks))
                }
            }
            if (!showIdentity) AppText(patientFieldText(PatientIdentityText.details(uiText, patient, dayLabel)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (expanded && showViewControls && !readOnly) FlowRow(horizontalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                com.hos.rushdpatients.ui.components.AppButton(onClick = onEdit, style = com.hos.rushdpatients.ui.components.AppButtonStyle.TONAL) { AppText(uiText(R.string.ui_ward_form_dialog_001)) }
            }

        }
    }
}

// ---------------- Expanded layouts ----------------

@Composable
private fun PatientIdentityHeader(
    patient: Patient,
    readOnly: Boolean,
    expanded: Boolean,
    pinned: Boolean,
    showViewControls: Boolean,
    canExpand: Boolean,
    animateExpansion: Boolean,
    onExpandToggle: () -> Unit,
    onPinToggle: () -> Unit,
    onPriorityChange: (Boolean) -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val uiText = rememberUiStrings()
    val indicatorMillis = com.hos.rushdpatients.ui.theme.LocalUiStyle.current.indicatorMillis
    val targetRotation = if (expanded) 180f else 0f
    val chevronRotation by animateFloatAsState(targetRotation,
        animationSpec = if (animateExpansion && indicatorMillis > 0) tween(indicatorMillis) else snap(),
        label = "patientChevron")

    PatientIdentityHeading(patient, modifier = Modifier.fillMaxWidth(), pinned = pinned,
        showAdmissionHistory = expanded && !showViewControls, hasActions = showViewControls,
        trailingContent = {
            if (showViewControls) Row(verticalAlignment = Alignment.CenterVertically) {
                if (canExpand) AppIconButton(
                    label = if (expanded) uiText(R.string.ui_patient_card_027) else uiText(R.string.ui_patient_card_028),
                    icon = AppIcons.ExpandMore,
                    iconModifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                    onClick = onExpandToggle)
                PatientMenu(priority = patient.isPriority, onPriorityChange = onPriorityChange,
                    onCopy = onCopy, onDelete = onDelete, pinned = pinned, onPinToggle = onPinToggle,
                    readOnly = readOnly)
            }
        })
}

@Composable
private fun CollapsedDiagnosis(patient: Patient) {
    if (patient.initialDiagnosis.isBlank()) {
        DiagnosisChip(patient.diagnosisType)
        return
    }
    val uiText = rememberUiStrings()
    val preview: @Composable (Modifier) -> Unit = { modifier ->
        AppClinicalSection(uiText(R.string.ui_patient_card_024), patient.initialDiagnosis,
            modifier = modifier, maxLines = 2, showHeading = false)
    }
    val minimumInlineWidth = UiLayout.patientFieldPairMinWidth * uiLayoutScale()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= minimumInlineWidth) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                DiagnosisChip(patient.diagnosisType)
                preview(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
                DiagnosisChip(patient.diagnosisType)
                preview(Modifier)
            }
        }
    }
}

@Composable
private fun SingleColumnDetail(patient: Patient, spacing: Dp) {
    val uiText = rememberUiStrings()
    val sections = listOf(Triple(uiText(R.string.ui_patient_form_dialog_011), patient.treatmentPlan, ClinicalTextKind.CLINICAL),
        Triple(uiText(R.string.ui_patient_form_dialog_012), patient.followUp, ClinicalTextKind.CLINICAL),
        Triple(uiText(R.string.ui_labs), patient.labText, ClinicalTextKind.LABS)).filter { it.second.isNotBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        sections.forEachIndexed { index, (title, content, kind) ->
            if (index > 0) AppDivider()
            AppClinicalSection(title, content, kind = kind)
        }
        if (patient.otherNotes.isNotBlank()) {
            var notesExpanded by remember(patient.id) { mutableStateOf(false) }
            if (sections.isNotEmpty()) AppDivider()
            com.hos.rushdpatients.ui.components.AppSectionHeader(
                title = uiText(R.string.patient_other_notes),
                expanded = notesExpanded,
                onToggle = { notesExpanded = !notesExpanded }
            )
            if (notesExpanded) AppText(patient.otherNotes)
        }
    }
}

// ---------------- Sub-composables ----------------

@Composable
private fun PatientMenu(priority: Boolean, onPriorityChange: (Boolean) -> Unit,
    onCopy: () -> Unit, onDelete: () -> Unit, pinned: Boolean, onPinToggle: () -> Unit, readOnly: Boolean) {
    val uiText = rememberUiStrings()
    var menu by remember { mutableStateOf(false) }
    Box {
        AppIconButton(label = uiText(R.string.ui_patient_card_030),
            icon = AppIcons.MoreVert,
            onClick = { menu = true },
            modifier = Modifier.size(UiSpacing.touchTarget),
            iconModifier = Modifier.size(UiSize.iconMedium))
        AppMenu(expanded = menu, onDismissRequest = { menu = false }) {
            AppMenuItem(text = { AppText(if (pinned) uiText(R.string.ui_patient_card_031) else uiText(R.string.ui_patient_card_032)) },
                leadingIcon = { Icon(if (pinned) AppIcons.Bookmark else AppIcons.BookmarkBorder, contentDescription = null) },
                onClick = { menu = false; onPinToggle() }, enabled = !readOnly)
            if (!readOnly) {
                AppMenuItem(text = { AppText(if (priority) uiText(R.string.ui_patient_card_017) else uiText(R.string.ui_patient_card_018)) },
                    onClick = { menu = false; onPriorityChange(!priority) })
                AppMenuItem(text = { AppText(uiText(R.string.ui_patient_card_019)) }, onClick = { menu = false; onCopy() })
                AppMenuItem(text = { AppText(uiText(R.string.ui_ward_patient_dialogs_001)) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun DiagnosisChip(type: DiagnosisType) {
    val uiText = rememberUiStrings()
    AppChip(text = type.uiLabel(uiText), colors = ContainerColors(Color.Transparent, MaterialTheme.colorScheme.onSurfaceVariant), outlined = true)
}

private class PatientCardSizeSpec(private val duration: State<Int>) : FiniteAnimationSpec<IntSize> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<IntSize, V>): VectorizedFiniteAnimationSpec<V> {
        val millis = duration.value
        return (if (millis > 0) tween<IntSize>(millis) else snap<IntSize>()).vectorize(converter)
    }
}
