package com.hos.rushdpatients.ui.ward

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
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
        runBlocking {
            val sample = requireNotNull(client.patients.getById("tea"))
            client.patients.upsertAll((1..24).map { index -> sample.copy(id = "filter-$index",
                responsibleResidentId = if (index <= 12) client.actor.id else null,
                tasks = listOf(com.hos.rushdpatients.data.model.PatientTask("task-$index", "فحص تجريبي"))) }, "today")
        }
        startNarrow()
        val shiftLabel = com.hos.rushdpatients.util.ShiftDate.arabicLabel(ward.dayLabel.value)
        val dateLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(shiftLabel, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(dateLayouts) }
        assertEquals(ResolvedTextDirection.Rtl, dateLayouts.single().getParagraphDirection(0))
        assertFalse("Arabic shift weekday/date must wrap without clipping", dateLayouts.single().hasVisualOverflow)
        for ((resource, expected) in listOf(R.string.sync_upload_data_only to "حفظ البيانات شبكيا",
            R.string.ward_save_pdf_online to "حفظها شبكيا وإرسال PDF")) {
            assertEquals(expected, label(resource))
            val node = compose.onNodeWithText(expected, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(ResolvedTextDirection.Rtl, layout.getParagraphDirection(0))
            assertFalse("Save action label must wrap without clipping", layout.hasVisualOverflow)
        }
        val options = compose.onNodeWithContentDescription(label(R.string.ui_ward_patient_list_controls_004), substring = true)
        val reset = compose.onNodeWithContentDescription(label(R.string.ui_ward_patient_list_controls_005), substring = true)
        val optionsLeft = options.getUnclippedBoundsInRoot().left
        val filters = listOf(R.string.ui_handover_dashboard_011, R.string.ui_ward_screen_010, R.string.ui_ward_screen_011)
        for (resource in filters) {
            val chip = compose.onNode(hasText(label(resource) + " ", substring = true) and hasClickAction())
            chip.performScrollTo()
            minimumTarget(chip)
            assertEquals(optionsLeft, options.getUnclippedBoundsInRoot().left)
            val bounds = chip.getUnclippedBoundsInRoot()
            val action = options.getUnclippedBoundsInRoot()
            assertTrue("Filter wrapped onto another row", bounds.top < action.bottom && bounds.bottom > action.top)
            chip.performClick()
            if (resource == R.string.ui_ward_screen_011) {
                compose.onNodeWithText(label(R.string.ui_ward_view_options_dialog_004)).assertIsDisplayed()
                compose.onNodeWithContentDescription(label(R.string.ui_ward_task_board_001)).performClick()
                chip.assertIsNotSelected()
            } else {
                chip.assertIsSelected()
                reset.assertIsDisplayed().assertIsEnabled().performClick()
                chip.assertIsNotSelected()
            }
        }
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_004)).performClick()
        listOf(R.string.assignment_manage_patients, R.string.assignment_manage_residents).forEach { resource ->
            val shortcut = compose.onNode(hasText(label(resource)) and hasClickAction())
            shortcut.performScrollTo().assertIsDisplayed()
            minimumTarget(shortcut)
        }
        compose.onNode(hasText(label(R.string.assignment_manage_residents)) and hasClickAction()).performClick()
        compose.waitUntil(10000) { route == Routes.RESIDENT_ASSIGNMENTS }
        val residentExportMatcher = hasText(label(R.string.resident_assignments_export_title)) and hasClickAction()
        compose.waitUntil(10000) { compose.onAllNodes(residentExportMatcher).fetchSemanticsNodes().size == 1 }
        val residentExport = compose.onNode(residentExportMatcher)
        residentExport.assertIsDisplayed().assertIsEnabled()
        minimumTarget(residentExport)
        residentExport.performClick()
        compose.waitUntil(10000) { route == Routes.RESIDENT_ASSIGNMENTS_EXPORT }
        compose.onNode(hasText(label(R.string.resident_assignments_export_preview)) and hasClickAction())
            .performScrollTo().assertIsEnabled()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10000) { route == Routes.RESIDENT_ASSIGNMENTS }
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10000) { route == Routes.WARD }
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
        compose.onNodeWithText("صغير").assertDoesNotExist()
        val fonts = listOf(R.string.ui_app_font_scale_002 to com.hos.rushdpatients.ui.theme.AppFontScale.NORMAL,
            R.string.ui_app_font_scale_003 to com.hos.rushdpatients.ui.theme.AppFontScale.LARGE,
            R.string.ui_app_font_scale_004 to com.hos.rushdpatients.ui.theme.AppFontScale.EXTRA_LARGE)
        for ((resource, font) in fonts) {
            val option = compose.onNodeWithText(label(resource))
            option.performScrollTo().assertIsDisplayed().performClick()
            compose.waitUntil(10000) { settingsVm.state.value.fontScale == font }
            option.assertIsSelected()
        }
        val label = label(R.string.ui_reduced_motion)
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().performClick()
        compose.waitUntil(10000) { settingsVm.state.value.uiPreferences.reducedMotion }
        onMain { widthDp = 480; heightDp = 420 }
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().assertIsOn()
        onMain { nav.popBackStack() }
        compose.onNodeWithText(label(R.string.ui_settings_screen_035)).performScrollTo().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS_DETAIL && settingsVm.state.value.uiPreferences.reducedMotion }
        compose.onNode(hasText(label) and isToggleable()).performScrollTo().assertIsOn()
        val saved = com.hos.rushdpatients.data.repository.DisplayPreferencesStore(client.context).get()
        assertTrue(saved.uiPreferences.reducedMotion)
        assertEquals(com.hos.rushdpatients.ui.theme.AppFontScale.EXTRA_LARGE, saved.fontScale)
    }
    @Test fun appearanceCardDetailsOverridesEarlierWardHeaderChoice() = runBlocking<Unit> {
        startNarrow()
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_006)).performClick()
        compose.waitUntil(10000) { ward.state.value.patientDetailsExpanded }
        compose.waitUntil(10000) {
            runBlocking { client.settings.getBoolean(AppConstants.SETTING_PATIENT_DETAILS_EXPANDED, false) }
        }
        onMain { nav.navigate(Routes.SETTINGS) }
        compose.waitUntil(10000) { route == Routes.SETTINGS && settingsVm.state.value.patientDetailsExpanded }
        compose.onNodeWithText(label(R.string.ui_settings_screen_035)).performScrollTo().performClick()
        compose.waitUntil(10000) { route == Routes.SETTINGS_DETAIL && settingsVm.state.value.patientDetailsExpanded }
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
        compose.onNodeWithContentDescription(label(R.string.ui_back)).assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { route == Routes.WARD }
        assertTrue(server.deliveredTexts.isEmpty())
    }

    private fun minimumTarget(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        val bounds = node.fetchSemanticsNode().touchBoundsInRoot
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
        val back = compose.onNodeWithContentDescription(label(R.string.ui_back))
        minimumTarget(back)
        back.performClick()
        compose.waitUntil(10000) { route == Routes.WARD }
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
