package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.window.layout.FoldingFeature
import com.hos.rushdpatients.ui.theme.UiLayout

/** Shared popup direction, safe viewport and hinge avoidance; callers own content and dismissal. */
@Composable
internal fun WardFullscreenDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    foldingFeature: FoldingFeature? = rememberWardFoldingFeature(),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties) {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                com.hos.rushdpatients.ui.components.AppDialogRoot(nativeRtl = true) {
                    Surface(Modifier.fillMaxSize(), color = containerColor) {
                        WardAdaptivePanes(
                            enableSplit = false, foldingFeature = foldingFeature,
                            listFraction = UiLayout.defaultListFraction, onListFractionChange = {},
                            modifier = Modifier.fillMaxSize(),
                            primary = {
                                Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) { content() }
                            }
                        )
                    }
                }
            }
        }
    }
}
