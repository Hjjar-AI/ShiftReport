package com.hos.rushdpatients.ui.ward

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.data.model.*
import com.hos.rushdpatients.domain.sort.GroupByMode
import com.hos.rushdpatients.testutil.captureWindowBitmap
import com.hos.rushdpatients.ui.theme.RushdPatientsTheme
import com.hos.rushdpatients.ui.theme.UiPreferences
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Exercises real cards at the ward's 200-patient limit; records debug timings, not a release SLA. */
@RunWith(AndroidJUnit4::class)
class PatientGridScrollTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var index = 0
    private val patients = (1..200).map { n -> Patient(id = "scroll-$n", name = "شاي تجريبي $n",
        sortOrder = n, initialDiagnosis = "تشخيص تجريبي", treatmentPlan = "خطة تجريبية",
        followUp = "متابعة تجريبية", labs = "نتائج تجريبية",
        tasks = listOf(PatientTask("task-$n", "مهمة تجريبية"))) }
    private fun show(expanded: Boolean, fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density.density, fontScale)) {
                RushdPatientsTheme(uiPreferences = UiPreferences(reducedMotion = true)) {
                    val grid = rememberLazyGridState()
                    LaunchedEffect(grid) { snapshotFlow { grid.firstVisibleItemIndex }.collect { index = it } }
                    Box(Modifier.fillMaxSize().testTag("patient-grid")) {
                        WardPatientGrid(WardUiState(loading = false, patients = patients, groupByMode = GroupByMode.NONE),
                            patients, false, grid, 48.dp, emptyList(), emptyList(), {}, {},
                            controlsContent = { Text("بيانات تجريبية — 200 مريض") }, headerContent = {},
                            patientCard = { patient, modifier -> PatientCard(PatientCardState(patient,
                                expanded = expanded), PatientCardActions.None, modifier) })
                    }
                }
            }
        }
        compose.waitForIdle()
    }
    @Test fun collapsedCardsScrollThroughLargeWardWithoutAnEmbeddedBackToTopBar() {
        show(false)
        repeat(6) { compose.onNodeWithTag("patient-grid").performTouchInput { swipeUp(durationMillis = 180) } }
        compose.runOnIdle { assertTrue("List did not advance", index > 0) }
        // The workspace owns the floating action; the reusable grid only owns scrolling.
        compose.onNodeWithText(compose.activity.getString(com.hos.rushdpatients.R.string.ui_back_to_top))
            .assertDoesNotExist()
    }
    @Test fun expandedCardsRemainScrollableAtLargeFontAndProduceReviewArtifact() {
        show(true, 1.8f)
        repeat(3) { compose.onNodeWithTag("patient-grid").performTouchInput { swipeUp(durationMillis = 200) } }
        compose.runOnIdle { assertTrue(index > 0) }
        val bitmap = captureWindowBitmap()
        try {
            File(compose.activity.getExternalFilesDir(null), "verification-artifacts").apply { mkdirs() }
                .resolve("patient-cards-rtl-large-font.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
        } finally { bitmap.recycle() }
    }
}
