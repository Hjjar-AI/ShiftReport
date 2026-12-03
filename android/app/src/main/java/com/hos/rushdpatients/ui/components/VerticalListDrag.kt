package com.hos.rushdpatients.ui.components

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput

internal fun Modifier.verticalListDrag(
    key: Any,
    enabled: Boolean,
    onStart: (Offset) -> Unit,
    onMove: (Float) -> Unit,
    onFinish: (cancelled: Boolean) -> Unit
): Modifier = pointerInput(key, enabled) {
    if (!enabled) return@pointerInput
    var started = false
    var start: Offset? = null
    fun finish(cancelled: Boolean) {
        val notify = started
        started = false
        start = null
        if (notify) onFinish(cancelled)
    }
    try {
        detectVerticalDragGestures(
            onDragStart = { start = it },
            onVerticalDrag = { _, pixels ->
                start?.let {
                    onStart(it - Offset(0f, pixels))
                    started = true
                    start = null
                }
                if (started) onMove(pixels)
            },
            onDragEnd = { finish(false) },
            onDragCancel = { finish(true) }
        )
    } finally {
        finish(true)
    }
}

internal fun verticalEdgeScrollFraction(pointerY: Float, height: Float, edge: Float): Float {
    val band = edge.coerceAtMost(height / 2f)
    if (band <= 0f) return 0f
    return when {
        pointerY < band -> ((pointerY - band) / band).coerceAtLeast(-1f)
        pointerY > height - band -> ((pointerY - height + band) / band).coerceAtMost(1f)
        else -> 0f
    }
}

internal suspend fun ScrollState.scrollWhileDragging(
    edge: Float,
    active: () -> Boolean,
    fraction: () -> Float,
    onScrolled: () -> Unit
) = scroll(MutatePriority.UserInput) {
    var lastFrame = withFrameNanos { it }
    while (active()) {
        val frame = withFrameNanos { it }
        val elapsed = ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
        lastFrame = frame
        val delta = fraction() * edge * 8 * elapsed
        if (delta != 0f && scrollBy(delta) != 0f) onScrolled()
    }
}
