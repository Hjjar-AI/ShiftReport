package com.hos.rushdpatients.ui.theme

import androidx.compose.ui.unit.dp

/** Control dimensions are minimums so Arabic labels and larger fonts can grow. */
object UiSize {
    val controlCompact = 32.dp
    val controlStandard = 40.dp
    val controlComfortable = 48.dp
    val aboutWordmark = 192.dp
    val pdfAppearancePreview = 72.dp
    val appWordmark = 320.dp
    val statusEdge = 8.dp
    val patientOrdinal = 32.dp
    val fieldMinHeight = UiSpacing.touchTarget
    // Keep floating labels clear of the outline even with compact layout gaps.
    val fieldLabelInset = 8.dp
    val iconXs = 12.dp
    val iconSmall = 16.dp
    val iconMedium = 20.dp
    val icon = 24.dp
    val iconXl = 32.dp
    val iconHero = 40.dp
    val emptyStateIcon = iconHero
    val loadingIndicator = 40.dp
    val progressStroke = 2.dp
}
