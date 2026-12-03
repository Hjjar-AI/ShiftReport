package com.hos.rushdpatients.ui.ward

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Clock control verifies expansion behavior only; native-clock tests measure scrolling. */
@RunWith(AndroidJUnit4::class)
class PatientCardExpansionTest {
    @get:Rule val compose = createComposeRule()
    private var expanded by mutableStateOf(false)
    private var individual by mutableStateOf(false)
    private fun show() {
        val patient = Patient(name = "شاي", initialDiagnosis = "تشخيص تجريبي", treatmentPlan = "خطة تجريبية",
            followUp = "متابعة تجريبية", labs = "نتائج تجريبية", otherNotes = "نص ملاحظات تجريبي")
        compose.setContent {
            RushdPatientsTheme(uiPreferences = UiPreferences()) {
                CompositionLocalProvider(LocalUiStyle provides LocalUiStyle.current.copy(expandMillis = 400, collapseMillis = 400)) {
                    PatientCard(PatientCardState(patient, expanded = expanded, animateExpansion = individual), PatientCardActions.None, Modifier.testTag("card"))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }
    private fun height(): Float {
        val bounds = compose.onNodeWithTag("card").getUnclippedBoundsInRoot()
        return (bounds.bottom - bounds.top).value
    }
    @Test fun firstIndividualExpansionRetainsIntermediateHeight() {
        show()
        val collapsed = height()
        compose.runOnIdle { individual = true; expanded = true }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100)
        val intermediate = height()
        compose.mainClock.advanceTimeBy(600)
        val complete = height()
        assertTrue("Individual expansion did not start", intermediate > collapsed)
        assertTrue("First expansion snapped instead of animating: collapsed=$collapsed intermediate=$intermediate complete=$complete", intermediate < complete)
    }
    @Test fun bulkExpansionCompletesWithoutWaitingForMotionDuration() {
        show()
        val collapsed = height()
        compose.runOnIdle { expanded = true }
        compose.mainClock.advanceTimeBy(48)
        val immediate = height()
        compose.mainClock.advanceTimeBy(600)
        assertTrue(immediate > collapsed)
        assertEquals("Bulk expansion must remain immediate", immediate, height(), .5f)
        compose.onNodeWithText("نص ملاحظات تجريبي").assertDoesNotExist()
        compose.onNodeWithText("ملاحظات أخرى").assertExists().performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("نص ملاحظات تجريبي").assertExists()
        compose.onNodeWithText("ملاحظات أخرى").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("نص ملاحظات تجريبي").assertDoesNotExist()
    }
    @Test fun individualCollapseAnimatesAndFollowingBulkExpansionIsImmediate() {
        show()
        compose.runOnIdle { individual = true; expanded = true }
        compose.mainClock.advanceTimeBy(600)
        val complete = height()
        compose.runOnIdle { expanded = false }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(80)
        val intermediate = height()
        compose.mainClock.advanceTimeBy(600)
        val collapsed = height()
        assertTrue("Individual collapse must retain an intermediate height", intermediate < complete && intermediate > collapsed)
        compose.runOnIdle { individual = false; expanded = true }
        compose.mainClock.advanceTimeBy(48)
        assertEquals("Bulk expansion after individual motion must be immediate", complete, height(), .5f)
    }
}
