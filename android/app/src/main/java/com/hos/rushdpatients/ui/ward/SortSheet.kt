package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.zIndex
import com.hos.rushdpatients.R
import com.hos.rushdpatients.domain.sort.SortDirection
import com.hos.rushdpatients.domain.sort.SortField
import com.hos.rushdpatients.domain.sort.SortSpec
import com.hos.rushdpatients.ui.components.AppCard
import com.hos.rushdpatients.ui.components.AppDialogConfirmAction
import com.hos.rushdpatients.ui.components.AppDialogDismissAction
import com.hos.rushdpatients.ui.components.AppDialogHeader
import com.hos.rushdpatients.ui.components.AppIconButton
import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.AppMenu
import com.hos.rushdpatients.ui.components.AppMenuItem
import com.hos.rushdpatients.ui.components.AppSheet
import com.hos.rushdpatients.ui.components.AppText
import com.hos.rushdpatients.ui.components.AppTextButton
import com.hos.rushdpatients.ui.components.UiStrings
import com.hos.rushdpatients.ui.components.appDialogBody
import com.hos.rushdpatients.ui.components.rememberUiStrings
import com.hos.rushdpatients.ui.theme.UiBorder
import com.hos.rushdpatients.ui.theme.UiDialog
import com.hos.rushdpatients.ui.theme.UiSize
import com.hos.rushdpatients.ui.theme.UiSpacing

/** Report review hosts the same editor as Ward View Options. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SortSheet(
    initial: SortSpec,
    saving: Boolean = false,
    onApply: (SortSpec) -> Unit,
    onDismiss: () -> Unit
) {
    val uiText = rememberUiStrings()
    val fontScale = LocalDensity.current.fontScale
    val scroll = rememberScrollState()
    val editor = remember(initial, scroll) { PatientSortEditorState(initial, scroll) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppSheet(onDismissRequest = { if (!saving) onDismiss() }, sheetState = sheetState) {
        SortEditorFontScale(fontScale) {
            Column(
                Modifier.fillMaxWidth().appDialogBody(UiDialog.sheetMaxHeight).padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.small)
            ) {
                AppDialogHeader(uiText(R.string.ui_sort_sheet_001))
                Box(Modifier.weight(1f, fill = false).then(editor.viewportModifier)) {
                    Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                        PatientSortOptions(editor, enabled = !saving)
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.small, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.small)
                ) {
                    AppDialogDismissAction(onClick = onDismiss, enabled = !saving)
                    AppDialogConfirmAction(
                        text = uiText(R.string.ui_sort_sheet_009),
                        onClick = { onApply(editor.spec) },
                        enabled = editor.canSave,
                        loading = saving
                    )
                }
            }
        }
    }
}

@Composable
internal fun SortEditorFontScale(fontScale: Float, content: @Composable () -> Unit) {
    val windowDensity = LocalDensity.current.density
    CompositionLocalProvider(LocalDensity provides Density(windowDensity, fontScale), content = content)
}

@Composable
internal fun PatientSortOptions(
    editor: PatientSortEditorState,
    enabled: Boolean
) {
    val uiText = rememberUiStrings()
    val rowGap = with(LocalDensity.current) { UiSpacing.small.roundToPx() }
    val scrollEdge = with(LocalDensity.current) { UiSpacing.touchTarget.toPx() }
    val dragging = editor.draggedField != null
    DisposableEffect(editor) {
        onDispose { editor.endDrag(cancelled = true) }
    }
    LaunchedEffect(editor, editor.draggedField, enabled, scrollEdge) {
        if (!enabled) editor.endDrag(cancelled = true)
        else if (dragging) editor.scroll.scroll(MutatePriority.UserInput) {
            var lastFrame = withFrameNanos { it }
            while (editor.draggedField != null) {
                val now = withFrameNanos { it }
                val elapsed = ((now - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
                lastFrame = now
                val delta = editor.edgeScrollFraction(scrollEdge) * scrollEdge * 8 * elapsed
                if (delta != 0f && scrollBy(delta) != 0f) editor.reorderDraggedRow()
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
        AppText(uiText(R.string.sort_drag_instruction), style = MaterialTheme.typography.bodySmall)
        Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
            editor.rows.forEachIndexed { index, row ->
                key(row.field) {
                    SortFieldRow(editor, row, index, rowGap, enabled)
                }
            }
        }
        if (editor.rows.none { it.enabled }) {
            AppText(uiText(R.string.ui_sort_sheet_011), style = MaterialTheme.typography.bodySmall)
        }
        AppTextButton(onClick = editor::restoreDefault, enabled = enabled && !dragging) {
            AppText(uiText(R.string.sort_restore_default))
        }
    }
}

@Composable
private fun SortFieldRow(
    editor: PatientSortEditorState,
    row: PatientSortRow,
    index: Int,
    rowGap: Int,
    enabled: Boolean
) {
    val uiText = rememberUiStrings()
    val label = fieldLabel(uiText, row.field)
    val dragging = editor.draggedField == row.field
    val controlsEnabled = enabled && editor.draggedField == null
    AppCard(
        modifier = Modifier.fillMaxWidth()
            .onSizeChanged { editor.recordHeight(row.field, it.height) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = editor.translationY(row.field) },
        border = UiBorder.stroke(selected = dragging)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = UiSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiSpacing.small)
        ) {
            SortDragHandle(editor, row.field, index, rowGap, label, enabled)
            Column(Modifier.weight(1f).padding(vertical = UiSpacing.small)) {
                AppText(label, style = MaterialTheme.typography.titleSmall)
                if (row.enabled) {
                    SortDirectionMenu(row, label, controlsEnabled) { editor.setDirection(row.field, it) }
                }
            }
            Switch(
                checked = row.enabled,
                onCheckedChange = { editor.setEnabled(row.field, it) },
                enabled = controlsEnabled,
                modifier = Modifier.sizeIn(minWidth = UiSpacing.touchTarget, minHeight = UiSpacing.touchTarget)
                    .semantics { contentDescription = label }
            )
        }
    }
}

@Composable
private fun SortDragHandle(
    editor: PatientSortEditorState,
    field: SortField,
    index: Int,
    rowGap: Int,
    label: String,
    enabled: Boolean
) {
    val uiText = rememberUiStrings()
    val up = uiText(R.string.sort_move_up)
    val down = uiText(R.string.sort_move_down)
    val controlsEnabled = enabled && editor.draggedField == null
    var menuOpen by remember { mutableStateOf(false) }
    val handle = remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box {
        AppIconButton(
            label = uiText(R.string.sort_reorder_field, label),
            icon = AppIcons.DragHandle,
            onClick = { if (controlsEnabled) menuOpen = true },
            enabled = enabled,
            modifier = Modifier
                .onGloballyPositioned { handle.value = it }
                .pointerInput(editor, field, rowGap, enabled) {
                    if (!enabled) return@pointerInput
                    var dragStart: Offset? = null
                    try {
                        detectVerticalDragGestures(
                            onDragStart = { dragStart = it },
                            onDragEnd = { if (editor.draggedField == field) editor.endDrag() },
                            onDragCancel = { if (editor.draggedField == field) editor.endDrag(cancelled = true) },
                            onVerticalDrag = { _, pixels ->
                                dragStart?.let {
                                    editor.startDrag(field, handle.value, it - Offset(0f, pixels), rowGap)
                                    dragStart = null
                                }
                                if (editor.draggedField == field) editor.dragBy(pixels)
                            }
                        )
                    } finally {
                        if (editor.draggedField == field) editor.endDrag(cancelled = true)
                    }
                }.semantics {
                    if (controlsEnabled) customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(up) { editor.moveBy(field, -1) })
                        if (index < editor.rows.lastIndex) add(CustomAccessibilityAction(down) { editor.moveBy(field, 1) })
                    }
                }
        )
        AppMenu(expanded = menuOpen && controlsEnabled, onDismissRequest = { menuOpen = false }) {
            if (index > 0) AppMenuItem(text = { AppText(up) }, onClick = {
                menuOpen = false
                editor.moveBy(field, -1)
            })
            if (index < editor.rows.lastIndex) AppMenuItem(text = { AppText(down) }, onClick = {
                menuOpen = false
                editor.moveBy(field, 1)
            })
        }
    }
}

@Composable
private fun SortDirectionMenu(
    row: PatientSortRow,
    label: String,
    enabled: Boolean,
    onSelect: (SortDirection) -> Unit
) {
    val uiText = rememberUiStrings()
    val currentDirection = directionLabel(uiText, row.field, row.level.direction)
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        AppTextButton(
            onClick = { menuOpen = true },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "$label، $currentDirection" }
        ) {
            AppText(currentDirection, Modifier.weight(1f, fill = false))
            Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(UiSize.iconSmall))
        }
        AppMenu(expanded = menuOpen && enabled, onDismissRequest = { menuOpen = false }) {
            SortDirection.entries.forEach { direction ->
                val isSelected = direction == row.level.direction
                AppMenuItem(
                    text = { AppText(directionLabel(uiText, row.field, direction)) },
                    modifier = Modifier.semantics { selected = isSelected },
                    trailingIcon = if (isSelected) ({ Icon(AppIcons.Check, contentDescription = null) }) else null,
                    onClick = { menuOpen = false; onSelect(direction) }
                )
            }
        }
    }
}

internal fun fieldLabel(uiText: UiStrings, field: SortField): String = uiText(when (field) {
    SortField.NAME -> R.string.ui_edit_patient_dialog_009
    SortField.GENDER -> R.string.ui_patient_demographic_fields_010
    SortField.DIAGNOSIS -> R.string.ui_patient_form_dialog_005
    SortField.DAYS_OF_ADMITTANCE -> R.string.sort_admission_duration
    SortField.SUPERVISOR -> R.string.ui_patient_form_dialog_017
})

private fun directionLabel(uiText: UiStrings, field: SortField, direction: SortDirection): String {
    val ascending = direction == SortDirection.ASC
    return uiText(when (field) {
        SortField.GENDER -> if (ascending) R.string.sort_men_first else R.string.sort_women_first
        SortField.DAYS_OF_ADMITTANCE -> if (ascending) R.string.sort_shortest_first else R.string.sort_longest_first
        SortField.NAME, SortField.SUPERVISOR -> if (ascending) R.string.sort_alphabetical else R.string.sort_reverse_alphabetical
        SortField.DIAGNOSIS -> if (ascending) R.string.ui_sort_sheet_013 else R.string.ui_sort_sheet_014
    })
}

internal fun sortReviewLabel(uiText: UiStrings, spec: SortSpec): String =
    if (spec.isEmpty) uiText(R.string.ui_sort_sheet_011) else spec.levels.joinToString(" ← ") {
        uiText(R.string.ui_edit_patient_dialog_014, fieldLabel(uiText, it.field), directionLabel(uiText, it.field, it.direction))
    }
