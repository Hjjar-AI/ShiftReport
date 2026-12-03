package com.hos.rushdpatients.ui.demo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.ClinicalRole
import com.hos.rushdpatients.domain.doctor.DoctorTeams
import com.hos.rushdpatients.domain.report.TextReportBuilder
import com.hos.rushdpatients.pdf.*
import com.hos.rushdpatients.testutil.*
import com.hos.rushdpatients.ui.components.UiStrings
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Exercises the actual demo shell and shared production workspaces without a clinical fixture. */
@RunWith(AndroidJUnit4::class)
class DemoWorkspaceInteractionTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var context: IsolatedPdfContext
    private lateinit var vm: DemoWardViewModel
    private val repository = InMemoryDemoWardRepository()
    private var scenario: ActivityScenario<IsolatedWorkflowActivity>? = null
    private fun main(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    @Before fun launchDemo() {
        context = IsolatedPdfContext()
        IsolatedWorkflowActivity.install = { activity ->
            val retained = activity.viewModelStore["demo"]
            vm = if (retained is DemoWardViewModel) retained else DemoWardViewModel(UiStrings(context), context,
                repository, PdfReportExporter(context), PdfAssignmentRenderer(context),
                MediaStoreSaver(), TextReportBuilder()).also { activity.viewModelStore.put("demo", it) }
        }
        IsolatedWorkflowActivity.content = { DemoWardScreen({}, vm) }
        scenario = ActivityScenario.launch(IsolatedWorkflowActivity::class.java)
        compose.waitForIdle()
    }
    @After fun closeDemo() { scenario?.close(); IsolatedWorkflowActivity.clearFixture(); context.cleanUp() }
    private fun drawer() {
        compose.onNodeWithContentDescription(text(R.string.ui_ward_navigation_chrome_004)).performClick()
    }
    private fun drawerButton(label: String) = compose.onNode(hasText(label) and hasClickAction() and
        hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)))

    @Test fun sharedBulkFoldAndUnfoldRepeatAndRetainCollapsedStateAfterRecreation() {
        repeat(3) {
            compose.onNodeWithContentDescription(text(R.string.ui_ward_navigation_chrome_006)).performClick()
            compose.onAllNodesWithContentDescription(text(R.string.ui_patient_card_027)).onFirst().assertExists()
            compose.onNodeWithContentDescription(text(R.string.ui_ward_navigation_chrome_005)).performClick()
            compose.onAllNodesWithContentDescription(text(R.string.ui_patient_card_027)).assertCountEquals(0)
            compose.onAllNodesWithContentDescription(text(R.string.ui_patient_card_028)).onFirst().assertExists()
        }
        scenario!!.recreate()
        compose.onNodeWithContentDescription(text(R.string.ui_ward_navigation_chrome_006)).assertExists()
        compose.onAllNodesWithContentDescription(text(R.string.ui_patient_card_027)).assertCountEquals(0)
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
    }

    @Test fun sharedTwoStepReportReviewSurvivesRecreationWithoutSending() {
        drawer()
        for (resource in listOf(R.string.ui_send_report, R.string.ward_save_pdf_online, R.string.sync_upload_data_only,
            R.string.assignments_export_title, R.string.resident_assignments_export_title)) {
            drawerButton(text(resource)).assertDoesNotExist()
        }
        drawerButton(text(R.string.assignment_manage_patients)).assertExists()
        drawerButton(text(R.string.assignment_manage_residents)).assertExists()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assertIsNotDisplayed()
        compose.onNode(hasText(text(R.string.ward_save_pdf_online)) and hasClickAction()).performClick()
        compose.onNodeWithText(text(R.string.ui_shift_doctor_picker_001)).assertExists()
        compose.onNode(hasText(text(R.string.ward_save_pdf_online), substring = true) and hasClickAction().not()).assertExists()
        compose.onNodeWithText(text(R.string.ui_report_preview_screen_024)).performScrollTo().performClick()
        compose.onNode(hasText(text(R.string.ui_report_preview_screen_031)) and isToggleable())
            .performScrollTo().performClick()
        compose.waitUntil(10000) { !vm.report.state.value.reportAsPdf }
        compose.onNode(hasText(text(R.string.ui_send_report), substring = true) and hasClickAction().not()).assertExists()
        assertTrue("Demo must have configured supervisor destinations", vm.report.state.value.supervisorTargets.any { it.chatId != null })
        val allDestinations = compose.onNodeWithText(text(R.string.ui_report_select_all_destinations))
        val generalResource = if (vm.report.state.value.reportsToResidents)
            R.string.residents_report_label else R.string.project_report_label
        val general = compose.onNode(hasText(text(generalResource)) and isToggleable())
        allDestinations.performScrollTo().performClick()
        compose.onNode(hasText(text(R.string.ui_send_report), substring = true) and hasClickAction().not()).assertExists()
        general.performScrollTo().performClick().assertIsOff()
        compose.onNode(hasText(text(R.string.ward_save_pdf_online), substring = true) and hasClickAction().not()).assertExists()
        general.performClick().assertIsOn()
        compose.onNode(hasText(text(R.string.ui_send_report), substring = true) and hasClickAction().not()).assertExists()
        // Return to text-only delivery before exercising the existing confirmation/recreation guard.
        allDestinations.performScrollTo().performClick()
        general.performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText(text(R.string.ui_report_preview_screen_017, text(R.string.ui_report_review_send_step))).performClick()
        val preview = hasText(text(R.string.report_full_preview_action)) and
            hasClickAction() and hasAnyAncestor(hasScrollAction())
        compose.onAllNodes(preview).onFirst().performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.ui_close)).performClick()
        compose.onNodeWithText(text(R.string.ui_report_preview_screen_062)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.ui_report_preview_screen_066, text(R.string.ui_send_report)))
            .performScrollTo().assertIsDisplayed()
        compose.onNode(hasText(text(R.string.ui_send_report)) and hasClickAction()).performClick()
        compose.onNode(hasText(text(R.string.ui_report_send_confirmation_001)) and hasAnyAncestor(isDialog()) and hasClickAction().not()).assertExists()
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
        scenario!!.recreate()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onAllNodes(preview).onFirst().assertIsEnabled().assertIsDisplayed()
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun sharedAssignmentsDrawerRouteOpensLocalPreviewWithoutReportRoster() {
        val original = repository.state.value
        val supervisor = original.doctors.first { it.clinicalRole == ClinicalRole.SUPERVISOR }
        val resident = DoctorTeams.assign(original.doctors.first { it.clinicalRole == ClinicalRole.RESIDENT }, supervisor.id)
        val patient = original.patients.first().copy(
            responsibleResidentId = resident.id,
            responsibleSpecialistId = supervisor.id
        )
        val published = original.copy(doctors = listOf(resident, supervisor),
            patients = listOf(patient), actorId = resident.id, shiftDoctorIds = emptyList())
        main {
            repository.state.value = published
            repository.publish(published)
        }
        drawer()
        drawerButton(text(R.string.assignments_export_title)).assertDoesNotExist()
        drawerButton(text(R.string.assignment_manage_patients)).performScrollTo().performClick()
        val export = compose.onNode(hasText(text(R.string.assignments_export_title)) and hasClickAction())
            .assertIsEnabled()
        val pendingPublication = compose.onNodeWithText(text(R.string.assignment_pending_publication))
        pendingPublication.assertDoesNotExist()
        val handle = compose.onNodeWithContentDescription(text(R.string.assignment_move_member, patient.displayName))
            .assertIsDisplayed()
        val emptyGroup = compose.onNodeWithText(text(R.string.assignment_no_supervisor)).assertIsDisplayed()
        val distance = emptyGroup.fetchSemanticsNode().boundsInRoot.center.y -
            handle.fetchSemanticsNode().boundsInRoot.center.y
        handle.performTouchInput { swipe(center, center + Offset(0f, distance), durationMillis = 450) }
        val save = compose.onNodeWithText(text(R.string.ui_save)).assertIsEnabled()
        export.assertDoesNotExist()
        assertEquals(supervisor.id, repository.state.value.patients.single().responsibleSpecialistId)
        save.performClick()
        compose.waitUntil(10000) { repository.state.value.patients.single().responsibleSpecialistId == null }
        assertEquals(resident.id, repository.state.value.patients.single().responsibleResidentId)
        val inDialog = hasAnyAncestor(isDialog())
        val confirmPublication = compose.onNode(hasText(text(R.string.sync_publish_confirm)) and hasClickAction() and inDialog)
        val cancelPublication = compose.onNode(hasText(text(R.string.ui_cancel)) and hasClickAction() and inDialog)
        confirmPublication.assertIsEnabled()
        assertEquals(published, repository.published)
        cancelPublication.performClick()
        assertNull(repository.state.value.patients.single().responsibleSpecialistId)
        assertEquals(published, repository.published)
        pendingPublication.assertExists()
        compose.onNode(hasText(text(R.string.assignment_review_publication)) and hasClickAction()).performClick()
        confirmPublication.assertIsEnabled()
        cancelPublication.performClick()
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
        export.assertIsEnabled().performClick()
        compose.onNodeWithText(text(R.string.assignments_export_preview)).assertIsEnabled()
        assertTrue(vm.report.state.value.doctors.isEmpty())
        assertTrue(vm.report.state.value.deliveryRecords.isEmpty())
        assertTrue(context.filesDir.listFiles().orEmpty().isEmpty())
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText(text(R.string.assignment_manage_patients)).assertExists()
        export.assertIsEnabled()

        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        drawer()
        drawerButton(text(R.string.assignment_manage_residents)).performScrollTo().performClick()
        val residentExport = compose.onNode(hasText(text(R.string.resident_assignments_export_title)) and hasClickAction())
            .assertIsEnabled()
        val residentRow = compose.onNode(hasText(resident.fullName) and hasClickAction())
        residentRow.performClick()
        compose.onNode(hasText(text(R.string.ui_team_management_dialog_001)) and hasClickAction() and inDialog).performClick()
        residentExport.assertDoesNotExist()
        save.assertIsEnabled()
        assertEquals(supervisor.id, repository.state.value.doctors.single { it.id == resident.id }.teamSupervisorId)
        residentRow.performClick()
        compose.onNode(hasText(supervisor.fullName) and hasClickAction() and inDialog).performClick()
        residentExport.assertIsEnabled().performClick()
        compose.onNode(hasText(text(R.string.resident_assignments_export_preview)) and hasClickAction()).assertIsEnabled()
        assertEquals(published, repository.published)
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText(text(R.string.assignment_manage_residents)).assertExists()
        residentExport.assertIsEnabled()
    }
}
