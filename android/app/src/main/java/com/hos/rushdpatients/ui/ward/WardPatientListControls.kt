package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.AppFilterChip
import com.hos.rushdpatients.ui.components.UiStrings
import androidx.annotation.StringRes


import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.hos.rushdpatients.ui.components.AppIconButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hos.rushdpatients.ui.components.uiNumber
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.theme.UiControlSize

/** View-only list controls. Saved sorting remains an explicit, separate action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WardPatientListControls(
    visibleCount: Int,
    totalCount: Int,
    presetCounts: Map<DashboardFilter, Int>,
    groupingLabel: String?,
    activeFilters: List<String>,
    selectedPreset: DashboardFilter?,
    onPreset: (DashboardFilter) -> Unit,
    onOptions: () -> Unit,
    onReset: () -> Unit,
    searchContent: @Composable () -> Unit = {}
) {
    val uiText = rememberUiStrings()
    Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
        searchContent()

        val description = listOfNotNull(
            uiText(R.string.ui_ward_patient_list_controls_004),
            uiText(R.string.ui_ward_patient_list_controls_001, uiNumber(visibleCount), uiNumber(totalCount)),
            groupingLabel
        ).joinToString(" • ")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiSpacing.controlGap)) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.controlGap)) {
                listOf(DashboardFilter.MINE to uiText(R.string.ui_handover_dashboard_011),
                    DashboardFilter.UNASSIGNED to uiText(R.string.ui_ward_screen_010), DashboardFilter.TASK_PENDING to uiText(R.string.ui_ward_screen_011)
                ).forEach { (preset, label) -> AppFilterChip(
                    selected = selectedPreset == preset, onClick = { onPreset(preset) },
                    label = { AppText("$label ${uiNumber(presetCounts[preset] ?: 0)}") },
                    size = UiControlSize.COMPACT) }
            }
            BadgedBox(badge = { if (activeFilters.isNotEmpty()) Badge(containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer) { AppText(uiNumber(activeFilters.size)) } }) {
                val resetDescription = (listOf(uiText(R.string.ui_ward_patient_list_controls_005)) +
                    activeFilters.distinct()).joinToString(" • ")
                AppIconButton(label = resetDescription, icon = AppIcons.RestartAlt,
                    enabled = activeFilters.isNotEmpty(), onClick = onReset)
            }
            AppIconButton(label = description, icon = AppIcons.Sort, onClick = onOptions)
        }

    }
}

internal enum class WardViewOption(@StringRes private val labelRes: Int) {
    SORT(R.string.ui_ward_patient_list_controls_012),
    GROUPING(R.string.ui_ward_patient_list_controls_010);

    fun label(uiText: UiStrings): String = uiText(labelRes)
}
