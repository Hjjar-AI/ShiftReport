package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.hos.rushdpatients.R
import com.hos.rushdpatients.domain.sort.GroupByMode
import com.hos.rushdpatients.ui.components.AppAlertDialog
import com.hos.rushdpatients.ui.components.AppDialogConfirmAction
import com.hos.rushdpatients.ui.components.AppDialogDismissAction
import com.hos.rushdpatients.ui.components.AppFilterChip
import com.hos.rushdpatients.ui.components.AppSectionIndex
import com.hos.rushdpatients.ui.components.AppText
import com.hos.rushdpatients.ui.components.AppTextButton
import com.hos.rushdpatients.ui.components.appDialogBody
import com.hos.rushdpatients.ui.components.rememberUiStrings
import com.hos.rushdpatients.ui.components.uiLabel
import com.hos.rushdpatients.ui.theme.UiDialog
import com.hos.rushdpatients.ui.theme.UiSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WardViewOptionsDialog(
    state: WardUiState,
    viewModel: WardController,
    selectedViewOption: WardViewOption,
    onSelectOption: (WardViewOption) -> Unit,
    onClose: () -> Unit
) {
    val uiText = rememberUiStrings()
    val fontScale = LocalDensity.current.fontScale
    val viewOptionsScroll = rememberScrollState()
    val editor = remember(state.sortSpec, viewOptionsScroll) {
        PatientSortEditorState(state.sortSpec, viewOptionsScroll)
    }
    val sorting = selectedViewOption == WardViewOption.SORT
    val editingSort = sorting && !state.isReadOnly
    LaunchedEffect(selectedViewOption) { viewOptionsScroll.scrollTo(0) }
    AppAlertDialog(
        onDismissRequest = { if (!state.saving) onClose() },
        title = {
            SortEditorFontScale(fontScale) {
                Column {
                    AppText(uiText(R.string.ui_ward_patient_list_controls_004))
                    AppSectionIndex(
                        sections = WardViewOption.entries.toList(),
                        selected = selectedViewOption,
                        label = { it.label(uiText) },
                        enabled = !state.saving,
                        onSelect = onSelectOption
                    )
                }
            }
        },
        text = {
            SortEditorFontScale(fontScale) {
                Box(Modifier.fillMaxWidth().appDialogBody(UiDialog.reviewBodyMaxHeight).then(editor.viewportModifier)) {
                    Column(Modifier.fillMaxWidth().verticalScroll(viewOptionsScroll)) {
                        if (editingSort) {
                            PatientSortOptions(editor, enabled = state.canMutate)
                        } else if (sorting) {
                            AppText(sortReviewLabel(uiText, state.sortSpec), style = MaterialTheme.typography.bodySmall)
                        } else {
                            AppText(uiText(R.string.ui_ward_view_options_dialog_007), style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(UiSpacing.small),
                                verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)
                            ) {
                                GroupByMode.entries.forEach { mode ->
                                    AppFilterChip(
                                        selected = state.groupByMode == mode,
                                        onClick = { viewModel.setGroupByMode(mode) },
                                        label = { AppText(mode.uiLabel(uiText)) },
                                        enabled = !state.saving
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            SortEditorFontScale(fontScale) {
                if (editingSort) {
                    AppDialogConfirmAction(
                        text = uiText(R.string.ui_sort_sheet_009),
                        onClick = { viewModel.applySort(editor.spec, onSuccess = onClose) },
                        enabled = state.canMutate && editor.canSave,
                        loading = state.saving
                    )
                } else {
                    AppTextButton(onClick = onClose, enabled = !state.saving) {
                        AppText(uiText(R.string.ui_done))
                    }
                }
            }
        },
        dismissButton = if (editingSort) ({
            SortEditorFontScale(fontScale) {
                AppDialogDismissAction(text = uiText(R.string.ui_cancel), onClick = onClose, enabled = !state.saving)
            }
        }) else null
    )
}
