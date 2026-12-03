package com.hos.rushdpatients.ui.about

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.theme.LocalUiPreferences
import com.hos.rushdpatients.ui.theme.UiMotion
import com.hos.rushdpatients.ui.theme.UiSpacing

/** MainActivity owns the fixed three-second deadline; tapping skips the intro. */
@Composable
internal fun SplashIntroScreen(
    onSkip: () -> Unit,
    onPress: () -> Unit = {},
    onRelease: () -> Unit = {}
) {
    val skipLabel = stringResource(R.string.about_splash_skip_label)
    val currentOnSkip by rememberUpdatedState(onSkip)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!entered) {
            withFrameNanos { }
            entered = true
        }
    }
    Box(Modifier.fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .pointerInput(Unit) { detectTapGestures(onTap = { currentOnSkip() }, onLongPress = {}, onPress = {
            currentOnPress()
            try { tryAwaitRelease() } finally { currentOnRelease() }
        }) }
        .semantics { onClick(label = skipLabel) { onSkip(); true } }
        .safeDrawingPadding(), contentAlignment = Alignment.Center) {
        AboutContent(
            subtitle = stringResource(R.string.about_splash_subtitle),
            wordmarkModifier = Modifier.splashEntrance(entered, slideFromStart = true),
            creditsModifier = Modifier.splashEntrance(entered)
        )
    }
}

/** Only the wordmark moves, so the credit sections stay aligned while fading in together. */
private fun Modifier.splashEntrance(entered: Boolean, slideFromStart: Boolean = false): Modifier = composed {
    val reducedMotion = LocalUiPreferences.current.reducedMotion
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val progress by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (slideFromStart) UiMotion.splashWordmarkMillis else 420,
            delayMillis = if (slideFromStart) 0 else 130,
            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
        ),
        label = "splashEntrance"
    )
    val travel = if (slideFromStart) with(LocalDensity.current) { UiSpacing.pageSection.toPx() } else 0f
    graphicsLayer {
        val fraction = if (reducedMotion) 1f else progress
        alpha = fraction
        translationX = direction * travel * (1f - fraction)
    }
}
