package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.AppIconButton
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import com.hos.rushdpatients.ui.components.AppCompactTopBar
import com.hos.rushdpatients.ui.components.uiNumber
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.hos.rushdpatients.util.ShiftDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WardHeader(
    state: WardUiState, viewMode: WardViewMode, patientDestination: Boolean,
    anyCardsExpanded: Boolean, foldingFeature: androidx.window.layout.FoldingFeature?,
    showAddAction: Boolean, showDeliveryNotice: Boolean = true,
    onMenu: () -> Unit, onToggleCards: () -> Unit, onAdd: () -> Unit,
    onSearch: () -> Unit, onWorkflow: () -> Unit
) {
    val uiText = rememberUiStrings()
    val dayLabel = LocalWardDayLabel.current
    Column {
    WardToolbarLayout(foldingFeature) {
        AppCompactTopBar(title = {
            AppText(when (viewMode) {
                WardViewMode.ALL, WardViewMode.MINE, WardViewMode.ACTIVITY -> uiText(R.string.ui_ward_navigation_chrome_001, uiNumber(state.patients.size))
                WardViewMode.DASHBOARD -> uiText(R.string.ui_ward_navigation_chrome_002)
            }, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() }, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (state.shift != null) {
                AppText(uiNumber(ShiftDate.arabicLabel(dayLabel)), modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                    textAlign = TextAlign.Start, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, navigation = {
            AppIconButton(label = uiText(R.string.ui_ward_navigation_chrome_004),
            icon = AppIcons.Menu,
            onClick = onMenu)
        }, actions = {
            if (patientDestination && state.patients.isNotEmpty()) {
                AppIconButton(label = if (anyCardsExpanded) uiText(R.string.ui_ward_navigation_chrome_005) else uiText(R.string.ui_ward_navigation_chrome_006),
            icon = if (anyCardsExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
            onClick = onToggleCards)
            }
            if (showAddAction && !state.isReadOnly && (!patientDestination || state.patients.isNotEmpty())) {
                AppIconButton(label = uiText(R.string.ui_add_patient),
            icon = AppIcons.Add,
            onClick = onAdd,
            enabled = state.shift != null &&
                    !state.loading && !state.saving && !state.syncing)
            }
            if (!patientDestination || state.patients.isNotEmpty()) AppIconButton(label = uiText(R.string.ui_ward_navigation_chrome_007),
            icon = AppIcons.Search,
            onClick = onSearch)
        })
    }
    if (showDeliveryNotice && (state.deliveryLogUnavailable || state.unresolvedDeliveries > 0)) WardDeliveryNotice(state, onNext = onWorkflow)
    }
}

@Composable
internal fun WardBottomNavigation(expandedWindow: Boolean,
    foldingFeature: androidx.window.layout.FoldingFeature?, viewMode: WardViewMode,
    isAdmin: Boolean, onDestination: (WardViewMode) -> Unit) {
    if (!expandedWindow) {
        WardToolbarLayout(foldingFeature) {
            PrimaryNavigationBar(viewMode = viewMode, isAdmin = isAdmin,
                onPatients = { onDestination(WardViewMode.ALL) },
                onDashboard = { onDestination(WardViewMode.DASHBOARD) },
                onActivity = { onDestination(WardViewMode.ACTIVITY) })
        }
    }
}
