package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.UiStrings

import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.util.ShiftDate
import java.time.LocalDate
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.ui.components.uiNumber
import com.hos.rushdpatients.ui.theme.UiLayout
import com.hos.rushdpatients.ui.theme.UiSize
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.theme.uiLayoutScale

internal object PatientIdentityText {
    fun details(
        uiText: UiStrings, patient: Patient, dayLabel: LocalDate = ShiftDate.current(),
        showAdmissionHistory: Boolean = true,
        showAdmissionNumber: Boolean = true
    ): String = buildList {
        add(buildString {
            append(if (patient.gender == Gender.MALE) uiText(R.string.ui_male) else uiText(R.string.ui_female))
            patient.ageOn(dayLabel)?.let { append(uiText(R.string.ui_patient_identity_004, uiNumber(it))) }
        })
        if (showAdmissionNumber && patient.admittanceNumber.isNotBlank()) {
            val label = if (showAdmissionHistory) R.string.ui_patient_identity_005 else R.string.ui_patient_identity_003
            add(uiText(label, uiNumber(patient.admittanceNumber)))
        }
        if (patient.hasCompanion) add(uiText(R.string.ui_patient_card_021))
        if (showAdmissionHistory) {
            patient.admittanceDate?.let { date ->
                add(uiText(R.string.ui_patient_identity_006, uiNumber(date)))
                patient.admittanceDaysOn(dayLabel)?.let { add(uiText(R.string.ui_patient_identity_007, uiNumber(it))) }
            }
        }
    }.joinToString(" • ")
}

/** Emphasize labels only in generated identity/team summaries, never in saved clinical text. */
internal fun patientFieldText(text: String) = buildAnnotatedString {
    append(text)
    Regex("""(?:^|•\s*)([^:•\n]+:)""").findAll(text).forEach { match ->
        val label = checkNotNull(match.groups[1])
        addStyle(SpanStyle(fontWeight = com.hos.rushdpatients.ui.theme.UiTypography.emphasizedWeight),
            label.range.first, label.range.last + 1)
    }
}

@Composable
internal fun PatientName(name: String, modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium) {
    AppText(name, modifier = modifier.semantics { heading() }, style = style, fontWeight = com.hos.rushdpatients.ui.theme.UiTypography.emphasizedWeight,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatientIdentityHeading(patient: Patient, modifier: Modifier = Modifier, pinned: Boolean = false,
    showAdmissionHistory: Boolean, hasActions: Boolean,
    trailingContent: @Composable () -> Unit) {
    val uiText = rememberUiStrings()
    val dayLabel = LocalWardDayLabel.current
    val detailStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal)
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
            FlowRow(verticalArrangement = Arrangement.spacedBy(UiSpacing.small),
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                if (pinned) Icon(AppIcons.Bookmark, contentDescription = uiText(R.string.ui_patient_identity_001), modifier = Modifier.size(UiSize.iconSmall))
                if (patient.isPriority) Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
                    Icon(AppIcons.Star, contentDescription = null,
                        tint = com.hos.rushdpatients.ui.theme.LocalClinicalColors.current.warning, modifier = Modifier.size(UiSize.iconSmall))
                    AppText(uiText(R.string.ui_patient_identity_002), style = MaterialTheme.typography.labelMedium,
                        color = com.hos.rushdpatients.ui.theme.LocalClinicalColors.current.warning)
                }
                val metadata = PatientIdentityText.details(uiText, patient, dayLabel, showAdmissionHistory,
                    showAdmissionNumber = false)
                AppText(patientFieldText(metadata), style = detailStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (patient.admittanceNumber.isNotBlank()) {
                val label = if (showAdmissionHistory) R.string.ui_patient_identity_005 else R.string.ui_patient_identity_003
                AppText(patientFieldText(uiText(label, uiNumber(patient.admittanceNumber))), style = detailStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val minimumInlineWidth = UiLayout.patientFieldPairMinWidth * uiLayoutScale()
    BoxWithConstraints(modifier) {
        val fullWidthDetails = hasActions && maxWidth < minimumInlineWidth
        Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.medium)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiSpacing.medium)) {
                    PatientName("${uiNumber(patient.sortOrder)} • ${patient.displayName}")
                    if (!fullWidthDetails) details()
                }
                trailingContent()
            }
            if (fullWidthDetails) details()
        }
    }
}
