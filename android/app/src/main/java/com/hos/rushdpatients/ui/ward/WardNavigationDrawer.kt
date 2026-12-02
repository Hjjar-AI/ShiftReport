package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DismissibleNavigationDrawer
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Initialize geometry before Material3's modal scrim can read the drawer offset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WardNavigationDrawer(
    drawerState: DrawerState,
    gesturesEnabled: Boolean,
    modifier: Modifier,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    if (drawerState.currentOffset.isNaN()) {
        // Material3 1.3.1's dismissible layout installs anchors before reading
        // its offset. Its modal layout defers anchors to the offset sheet's
        // placement, which can remain uninitialized on Android 6 behind a draw
        // guard. Bootstrap only geometry; no drawer controls or ward content are
        // exposed here. Keep the saved Open/Closed value throughout.
        DismissibleNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = false,
            modifier = modifier,
            drawerContent = {
                Box(Modifier.width(DrawerDefaults.MaximumDrawerWidth).fillMaxHeight())
            }
        ) { Box(Modifier.fillMaxSize()) }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = gesturesEnabled,
            modifier = modifier,
            drawerContent = drawerContent,
            content = content
        )
    }
}
