// The pinned replacement starts with NaN; retain the finite-start public swipe state.
@file:Suppress("DEPRECATION")
@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package com.hos.rushdpatients.ui.ward

import android.util.Log
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.FractionalThreshold
import androidx.compose.material.SwipeableState
import androidx.compose.material.swipeable
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.hos.rushdpatients.R
import com.hos.rushdpatients.config.BuildConfigExt
import com.hos.rushdpatients.ui.components.rememberUiStrings
import com.hos.rushdpatients.ui.theme.UiMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Positions are relative to layout direction; no uninitialized floating-point value. */
internal fun wardDrawerAnchors(width: Float): Map<Float, DrawerValue> {
    require(width.isFinite() && width > 0f)
    return mapOf(-width to DrawerValue.Closed, 0f to DrawerValue.Open)
}

/** Keep both storage and first-layout presentation finite on the pinned Android 6 runtime. */
@Stable
internal class WardDrawerState(private val initial: DrawerValue, width: Float,
    private val diagnostics: Boolean = false) {
    var sheetWidth by mutableFloatStateOf(width)
        private set
    internal var anchors by mutableStateOf(wardDrawerAnchors(width))
        private set
    private var sheetMeasured by mutableStateOf(false)
    internal val swipe = SwipeableState(
        initialValue = initial,
        animationSpec = tween<Float>(UiMotion.drawerMillis)
    )
    // Hide the initial closed sheet even before the modifier synchronously attaches anchors.
    val currentOffset: Float get() = if (sheetMeasured) swipe.offset.value
        else if (initial == DrawerValue.Closed) -sheetWidth else 0f
    val isOpen: Boolean get() = swipe.currentValue == DrawerValue.Open || swipe.targetValue == DrawerValue.Open
    private fun trace(phase: String) {
        if (diagnostics) Log.i("ShiftReportVerification", "drawer_state phase=$phase" +
            " offset=$currentOffset width=$sheetWidth" +
            " closed=${anchors.entries.single { it.value == DrawerValue.Closed }.key}" +
            " open=${anchors.entries.single { it.value == DrawerValue.Open }.key}" +
            " current=${swipe.currentValue.ordinal} target=${swipe.targetValue.ordinal}" +
            " anchors=${anchors.size}")
    }
    fun observeInitialization() {
        trace("initialize_before")
        if (diagnostics) {
            // Separate runtime comparison/storage diagnosis from the shipping drawer state.
            val nanProbe = mutableFloatStateOf(Float.NaN)
            val finiteProbe = mutableFloatStateOf(0f)
            nanProbe.floatValue = -sheetWidth
            finiteProbe.floatValue = -sheetWidth
            Log.i("ShiftReportVerification", "drawer_probe nanBits=${nanProbe.floatValue.toRawBits()}" +
                " finiteBits=${finiteProbe.floatValue.toRawBits()} expectedBits=${(-sheetWidth).toRawBits()}")
        }
        trace("initialize_after")
    }
    internal fun resize(width: Float) {
        if (width.isFinite() && width > 0f) {
            sheetMeasured = true
            if (width == sheetWidth) return
            sheetWidth = width
            anchors = wardDrawerAnchors(width)
            trace("resize")
        }
    }
    suspend fun open() {
        trace("open_before")
        try { swipe.animateTo(DrawerValue.Open) } finally { trace("open_after") }
    }
    suspend fun close() {
        trace("close_before")
        try { swipe.animateTo(DrawerValue.Closed) } finally { trace("close_after") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberWardDrawerState(): WardDrawerState {
    val density = LocalDensity.current
    val width = with(density) { DrawerDefaults.MaximumDrawerWidth.toPx() }
    // Temporary scalar-only diagnosis in debug and the isolated offline Demo.
    val diagnostics = BuildConfigExt.isDebug || LocalContext.current.packageName.endsWith(".demo")
    val state = rememberSaveable(saver = Saver<WardDrawerState, DrawerValue>(
        save = { it.swipe.currentValue },
        restore = { WardDrawerState(it, width, diagnostics) }
    )) { WardDrawerState(DrawerValue.Closed, width, diagnostics) }
    LaunchedEffect(state) { state.observeInitialization() }
    return state
}

/** Material3 sheet and scrim presentation with the existing finite-start swipe state. */
@OptIn(ExperimentalMaterial3Api::class)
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
    Box(modifier.fillMaxSize().clipToBounds().swipeable(
        state = drawerState.swipe,
        anchors = drawerState.anchors,
        orientation = Orientation.Horizontal,
        reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
        enabled = gesturesEnabled,
        thresholds = { _, _ -> FractionalThreshold(UiMotion.drawerPositionThreshold) },
        velocityThreshold = UiMotion.drawerVelocity,
        resistance = null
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
