package com.hos.rushdpatients.ui.demo

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.*
import com.hos.rushdpatients.ui.ward.*

internal enum class DemoDestination(@StringRes private val titleRes: Int) {
    PATIENTS(R.string.ui_patients), DASHBOARD(R.string.ui_ward_drawer_010),
    ASSIGNMENTS(R.string.assignments_export_title),
    RESIDENT_ASSIGNMENTS_EXPORT(R.string.resident_assignments_export_title),
    PATIENT_ASSIGNMENTS(R.string.assignment_manage_patients), RESIDENT_ASSIGNMENTS(R.string.assignment_manage_residents), ABOUT(R.string.ui_ward_drawer_028),
    GUIDE(R.string.guide_title), DELIVERY_HISTORY(R.string.ui_ward_synchronization_006),
    TEAM(R.string.ui_doctors_screen_001), REPORT(R.string.ui_demo_navigation_009), SETTINGS(R.string.ui_settings);
    fun title(uiText: UiStrings): String = uiText(titleRes)
}

/** Production drawer with a small, explicitly demo-only session-control slot. */
@Composable
internal fun DemoDrawer(
    state: DemoWardState, ward: WardUiState, busy: Boolean,
    onAction: (WardDrawerAction) -> Unit,
    onUndoFetch: (() -> Unit)?, onActor: () -> Unit, onReset: () -> Unit, onExit: () -> Unit
) {
    val uiText = rememberUiStrings()
    WardDrawer(ward, state.actor.fullName, isAdmin = true, isPermanentAdmin = false,
        online = false, onAction = onAction, additionalActions = {
            AppNotice(uiText(R.string.demo_simulation_notice))
            if (onUndoFetch != null) AppTextButton(onClick = onUndoFetch, enabled = !busy) {
                AppText(uiText(R.string.demo_undo_fetch))
            }
            AppTextButton(onClick = onActor, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                AppText(uiText(R.string.ui_demo_secondary_screens_011))
            }
            AppTextButton(onClick = onReset, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                AppText(uiText(R.string.ui_demo_navigation_005))
            }
            AppOutlinedButton(onClick = onExit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                AppText(uiText(R.string.ui_demo_navigation_006))
            }
        })
}
