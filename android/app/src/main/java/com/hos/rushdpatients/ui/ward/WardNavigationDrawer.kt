package com.hos.rushdpatients.ui.ward

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings
import com.hos.rushdpatients.ui.theme.UiMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Seed both anchors before any drawing; never rely on Material3's deferred offset initialization. */
@Stable
@OptIn(ExperimentalFoundationApi::class)
internal class WardDrawerState(initial: DrawerValue, width: Float, velocity: () -> Float) {
    var sheetWidth by mutableFloatStateOf(width)
        private set
    internal val anchored = AnchoredDraggableState(
        initialValue = initial,
        anchors = anchors(width),
        positionalThreshold = { it * UiMotion.drawerPositionThreshold },
        velocityThreshold = velocity,
        snapAnimationSpec = tween<Float>(UiMotion.drawerMillis),
        decayAnimationSpec = exponentialDecay<Float>()
    )
    val currentOffset: Float get() = anchored.offset
    val isOpen: Boolean get() = anchored.currentValue == DrawerValue.Open || anchored.targetValue == DrawerValue.Open
    internal fun resize(width: Float) {
        if (width > 0f && width != sheetWidth) {
            sheetWidth = width
            anchored.updateAnchors(anchors(width))
        }
    }
    suspend fun open() = anchored.animateTo(DrawerValue.Open)
    suspend fun close() = anchored.animateTo(DrawerValue.Closed)
    private fun anchors(width: Float) = DraggableAnchors {
        DrawerValue.Closed at -width
        DrawerValue.Open at 0f
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun rememberWardDrawerState(): WardDrawerState {
    val density = LocalDensity.current
    val width = with(density) { DrawerDefaults.MaximumDrawerWidth.toPx() }
    val velocity by rememberUpdatedState(with(density) { UiMotion.drawerVelocity.toPx() })
    return rememberSaveable(saver = Saver<WardDrawerState, DrawerValue>(
        save = { it.anchored.currentValue },
        restore = { WardDrawerState(it, width) { velocity } }
    )) { WardDrawerState(DrawerValue.Closed, width) { velocity } }
}

/** Material sheet and scrim presentation with initialized public Foundation drag state. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun WardNavigationDrawer(
    drawerState: WardDrawerState,
    gesturesEnabled: Boolean,
    modifier: Modifier,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val uiText = rememberUiStrings()
    val closeLabel = uiText(R.string.ui_close)
    val paneLabel = uiText(R.string.ui_ward_navigation_chrome_004)
    val scrim = DrawerDefaults.scrimColor
    Box(modifier.fillMaxSize().clipToBounds().anchoredDraggable(
        state = drawerState.anchored,
        orientation = Orientation.Horizontal,
        reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
        enabled = gesturesEnabled
    )) {
        Box { content() }
        val dismissScrim = if (drawerState.isOpen) Modifier.pointerInput(drawerState) {
            detectTapGestures { scope.launch { drawerState.close() } }
        }.semantics(mergeDescendants = true) {
            contentDescription = closeLabel
            onClick { scope.launch { drawerState.close() }; true }
        } else Modifier
        Canvas(Modifier.matchParentSize().then(dismissScrim)) {
            val offset = drawerState.currentOffset.takeIf { it.isFinite() } ?: -drawerState.sheetWidth
            val fraction = (1f + offset / drawerState.sheetWidth).coerceIn(0f, 1f)
            drawRect(scrim, alpha = fraction)
        }
        Box(Modifier.offset {
            val offset = drawerState.currentOffset.takeIf { it.isFinite() } ?: -drawerState.sheetWidth
            IntOffset(offset.roundToInt(), 0)
        }
            .onSizeChanged { drawerState.resize(it.width.toFloat()) }
            .semantics {
                paneTitle = paneLabel
                if (drawerState.isOpen) dismiss { scope.launch { drawerState.close() }; true }
            }) { drawerContent() }
    }
}
