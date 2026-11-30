package com.hos.rushdpatients.ui.ward

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.R
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.testutil.openPatientEditor
import com.hos.rushdpatients.testutil.ensureLabGroup
import com.hos.rushdpatients.testutil.ProductionUiFixture
import com.hos.rushdpatients.ui.navigation.Routes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductionAdaptiveScreensTest : ProductionUiFixture() {
    @get:Rule val compose = createEmptyComposeRule()
    private fun label(id: Int, vararg args: Any) = client.context.getString(id, *args)
    private fun startNarrow(scale: Float = 1.6f) {
        widthDp = 320; heightDp = 600; fontScale = scale; launch()
        compose.waitUntil(10000) { route == Routes.WARD && !ward.state.value.loading }
    }
    @Test fun narrowLargeFontDrawerStillNavigatesToRealSettings() {
        startNarrow()
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_004)).performClick()
        compose.onNodeWithText(label(R.string.drawer_settings_administration)).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.ui_ward_drawer_018)).performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS && settingsVm.state.value.doctorName.isNotEmpty() }
        compose.onNodeWithText(client.actor.fullName).assertExists()
        assertTrue(server.deliveredTexts.isEmpty())
    }
    @Test fun largeFontSettingsTogglePersistsAcrossNavigationAndWidthChange() = runBlocking<Unit> {
        startNarrow(); onMain { nav.navigate(Routes.SETTINGS) }
        compose.waitUntil(10000) { route == Routes.SETTINGS && settingsVm.state.value.doctorName.isNotEmpty() }
        compose.onNodeWithText(label(R.string.ui_settings_screen_035)).performScrollTo().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS_DETAIL }
        val label = label(R.string.ui_reduced_motion)
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().performClick()
        compose.waitUntil(10000) { settingsVm.state.value.uiPreferences.reducedMotion }
        onMain { widthDp = 480; heightDp = 420 }
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().assertIsOn()
        onMain { nav.popBackStack() }
        compose.onNodeWithText(label(R.string.ui_settings_screen_035)).performScrollTo().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS_DETAIL && settingsVm.state.value.uiPreferences.reducedMotion }
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().assertIsOn()
        assertTrue(com.hos.rushdpatients.ui.theme.UiPreferences.decode(client.settings.get(com.hos.rushdpatients.config.AppConstants.SETTING_UI_PREFERENCES)).reducedMotion)
    }
    @Test fun appearanceCardDetailsOverridesEarlierWardHeaderChoice() = runBlocking<Unit> {
        startNarrow()
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_006)).performClick()
        compose.waitUntil(10000) { ward.state.value.patientDetailsExpanded }
        onMain { nav.navigate(Routes.SETTINGS) }
        compose.waitUntil(10000) { route == Routes.SETTINGS && settingsVm.state.value.patientDetailsExpanded }
        compose.onNodeWithText(label(R.string.ui_settings_screen_035)).performScrollTo().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS_DETAIL }
        val details = compose.onNode(hasText(label(R.string.settings_expand_patient_cards)) and isToggleable())
        details.performScrollTo().assertIsOn().performClick()
        compose.waitUntil(10000) { !settingsVm.state.value.patientDetailsExpanded }
        details.assertIsOff()
        assertFalse(client.settings.getBoolean(AppConstants.SETTING_PATIENT_DETAILS_EXPANDED, true))
        onMain { nav.popBackStack(Routes.WARD, inclusive = false) }
        compose.waitUntil(10000) { route == Routes.WARD && !ward.state.value.patientDetailsExpanded }
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_028)).assertExists()
    }
    @Test fun largeFontDoctorFormKeepsSaveReachableWhileTypingWithIme() = runBlocking<Unit> {
        startNarrow(); onMain { nav.navigate(Routes.DOCTORS) }
        compose.waitUntil(10000) { route == Routes.DOCTORS && !doctorVm.state.value.loading }
        compose.onNodeWithContentDescription(label(R.string.ui_doctors_screen_050, client.actor.fullName))
            .performScrollTo()
        // Move the target clear of the floating Add action before a real pointer tap.
        compose.onNode(hasScrollToIndexAction()).performTouchInput {
            swipeUp(startY = height * .8f, endY = height * .4f, durationMillis = 250)
        }
        compose.onNodeWithContentDescription(label(R.string.ui_doctors_screen_050, client.actor.fullName))
            .assertIsDisplayed().performClick()
        compose.onNode(hasSetTextAction() and hasText(label(R.string.ui_add_edit_doctor_dialog_003)))
            .performScrollTo().assertTextContains("أرز", substring = true).performClick().performTextReplacement("صنوبر")
        compose.onNodeWithText(label(R.string.ui_save)).assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { !doctorVm.state.value.saving }
        assertNull(doctorVm.state.value.operationIssue)
        assertEquals("صنوبر", client.doctors.getById(client.actor.id)?.firstName)
    }
    @Test fun shortLargeFontReportKeepsDoctorSelectorAndFooterActionReachable() {
        startNarrow(); onMain { heightDp = 400; nav.navigate(Routes.reportPreview("today")) }
        compose.waitUntil(10000) { route == Routes.REPORT_PREVIEW && !report.state.value.loading }
        compose.onNodeWithText(label(R.string.ui_shift_doctor_picker_001)).assertExists()
        compose.onNodeWithText(label(R.string.ui_report_preview_screen_017, label(R.string.ui_report_review_send_step)))
            .assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText(label(R.string.ui_cancel)).assertIsDisplayed().assertIsEnabled()
        assertTrue(server.deliveredTexts.isEmpty())
    }

    private fun minimumTarget(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val minimum = 48 * client.context.resources.displayMetrics.density
        assertTrue("Target width ${bounds.width} < 48dp", bounds.width >= minimum - 1)
        assertTrue("Target height ${bounds.height} < 48dp", bounds.height >= minimum - 1)
    }

    @Test fun twoHundredPercentReportFontKeepsLabelledFooterTargetsReachable() {
        startNarrow(scale = 2f)
        onMain { nav.navigate(Routes.reportPreview("today")) }
        compose.waitUntil(10000) { route == Routes.REPORT_PREVIEW && !report.state.value.loading }
        compose.onNodeWithText(label(R.string.ui_shift_doctor_picker_001)).assertExists()
        minimumTarget(compose.onNodeWithText(label(R.string.ui_report_preview_screen_017,
            label(R.string.ui_report_review_send_step))))
        minimumTarget(compose.onNodeWithText(label(R.string.ui_cancel)))
        assertTrue(server.deliveredTexts.isEmpty())
    }

    @Test fun focusedEditorDraftSurvivesWindowResizeWithLargeFontAndFixedSaveCancel() = runBlocking<Unit> {
        startNarrow(scale = 2f)
        compose.openPatientEditor("شاي")
        compose.ensureLabGroup()
        val field = hasSetTextAction() and hasText(label(R.string.lab_group_results), substring = true)
        compose.onNode(field).performScrollTo().performClick().performTextInput("مسودة نافذة ضيقة")
        compose.onNode(field).assertIsFocused()
        onMain { widthDp = 480; heightDp = 420 }
        compose.onNode(field).performScrollTo().assertTextContains("مسودة نافذة ضيقة", substring = true)
        minimumTarget(compose.onNodeWithText(label(R.string.ui_save)))
        minimumTarget(compose.onNodeWithText(label(R.string.ui_cancel)))
        compose.onNodeWithText(label(R.string.ui_cancel)).performClick()
        assertFalse(requireNotNull(client.patients.getById("tea")).labs.contains("مسودة نافذة ضيقة"))
        assertTrue(server.deliveredTexts.isEmpty())
    }
}
