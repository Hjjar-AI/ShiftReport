package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.hos.rushdpatients.domain.sort.SortDirection
import com.hos.rushdpatients.domain.sort.SortField
import com.hos.rushdpatients.domain.sort.SortLevel
import com.hos.rushdpatients.domain.sort.SortSpec

internal data class PatientSortRow(val level: SortLevel, val enabled: Boolean) {
    val field get() = level.field
}

internal class PatientSortEditorState(
    initial: SortSpec,
    val scroll: ScrollState
) {
    private class Drag(
        val field: SortField,
        val originalRows: List<PatientSortRow>,
        val startTop: Float,
        val startScroll: Int,
        val startPointerY: Float,
        val rowGap: Int
    ) {
        var pointerY by mutableFloatStateOf(startPointerY)
    }

    var rows by mutableStateOf(rowsFor(initial))
        private set
    val spec get() = SortSpec(rows.filter { it.enabled }.map { it.level })
    private val savedSpec = spec
    val canSave get() = draggedField == null && spec != savedSpec

    private val rowHeights = mutableStateMapOf<SortField, Int>()
    private var viewport: LayoutCoordinates? = null
    private var drag by mutableStateOf<Drag?>(null)
    val draggedField get() = drag?.field
    val viewportModifier = Modifier.onGloballyPositioned { viewport = it }

    fun restoreDefault() {
        rows = rowsFor(SortSpec.DEFAULT)
    }

    fun setEnabled(field: SortField, enabled: Boolean) {
        rows = rows.map { if (it.field == field) it.copy(enabled = enabled) else it }
    }

    fun setDirection(field: SortField, direction: SortDirection) {
        rows = rows.map { if (it.field == field) it.copy(level = it.level.copy(direction = direction)) else it }
    }

    fun moveBy(field: SortField, offset: Int): Boolean {
        if (drag != null) return false
        val from = rows.indexOfFirst { it.field == field }
        return move(from, from + offset)
    }

    fun recordHeight(field: SortField, height: Int) {
        rowHeights[field] = height
    }

    fun startDrag(field: SortField, handle: LayoutCoordinates?, touch: Offset, rowGap: Int) {
        val visibleArea = viewport?.takeIf { it.isAttached } ?: return
        if (drag != null || handle?.isAttached != true || rows.any { it.field !in rowHeights }) return
        val index = rows.indexOfFirst { it.field == field }
        if (index == -1) return
        drag = Drag(field, rows, rowTop(index, rowGap), scroll.value,
            visibleArea.localPositionOf(handle, touch).y, rowGap)
    }

    fun dragBy(pixels: Float) {
        val active = drag ?: return
        active.pointerY += pixels
        reorderDraggedRow()
    }

    fun endDrag(cancelled: Boolean = false) {
        val active = drag ?: return
        if (cancelled) rows = active.originalRows
        drag = null
    }

    fun translationY(field: SortField): Float {
        val active = drag ?: return 0f
        if (active.field != field) return 0f
        val index = rows.indexOfFirst { it.field == field }
        return draggedTop(active) - rowTop(index, active.rowGap)
    }

    // The finger stays in viewport coordinates as the list scrolls beneath it.
    fun edgeScrollFraction(edge: Float): Float {
        val active = drag ?: return 0f
        val height = viewport?.takeIf { it.isAttached }?.size?.height ?: return 0f
        val band = edge.coerceAtMost(height / 2f)
        if (band <= 0f) return 0f
        return when {
            active.pointerY < band -> ((active.pointerY - band) / band).coerceAtLeast(-1f)
            active.pointerY > height - band -> ((active.pointerY - height + band) / band).coerceAtMost(1f)
            else -> 0f
        }
    }

    fun reorderDraggedRow() {
        val active = drag ?: return
        val current = rows.indexOfFirst { it.field == active.field }
        val center = draggedTop(active) + rowHeights.getValue(active.field) / 2f
        var top = 0f
        var destination = current
        for ((index, row) in rows.withIndex()) {
            val height = rowHeights.getValue(row.field)
            val midpoint = top + height / 2f
            if (index < current && center < midpoint) {
                destination = index
                break
            }
            if (index > current && center > midpoint) destination = index
            top += height + active.rowGap
        }
        move(current, destination)
    }

    private fun draggedTop(active: Drag): Float =
        active.startTop + active.pointerY - active.startPointerY + scroll.value - active.startScroll

    private fun rowTop(index: Int, gap: Int): Float =
        rows.take(index).sumOf { rowHeights.getValue(it.field) + gap }.toFloat()

    private fun move(from: Int, to: Int): Boolean {
        if (from == to || from !in rows.indices || to !in rows.indices) return false
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }

    private fun rowsFor(spec: SortSpec): List<PatientSortRow> {
        val levels = spec.levels.distinctBy { it.field }
        return levels.map { PatientSortRow(it, enabled = true) } +
            SortField.entries.filter { field -> levels.none { it.field == field } }
                .map { PatientSortRow(SortLevel(it), enabled = false) }
    }
}
