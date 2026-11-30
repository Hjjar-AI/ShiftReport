package com.hos.rushdpatients.ui.ward

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.ClinicalRole
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.data.model.DoctorOptions
import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.ui.doctors.AddEditDoctorDialog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StaleEditReviewInteractionTest {
    @get:Rule val compose = createComposeRule()
    private var kept = 0; private var usedSaved = 0; private var dismissed = 0
    private fun label(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private fun show(available: Boolean) {
        compose.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MaterialTheme { StaleEditReviewDialog(listOf(Triple("تحاليل", "مسودة محلية", "نتيجة محفوظة")), available,
                onKeepDraft = { kept++ }, onUseSaved = { usedSaved++ }, onDismiss = { dismissed++ }) }
        } }
    }
    @Test fun reviewDisplaysBothVersionsWithoutApplyingEither() {
        show(true)
        compose.onNodeWithText("مسودة محلية", substring = true).assertExists()
        compose.onNodeWithText("نتيجة محفوظة", substring = true).assertExists()
        compose.runOnIdle { assertEquals(0, kept); assertEquals(0, usedSaved) }
    }
    @Test fun unavailableRecordDisablesBothReplacementActionsButAllowsReturn() {
        show(false)
        compose.onNodeWithText(label(R.string.ui_stale_edit_review_dialog_008)).assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.ui_stale_edit_review_dialog_009)).assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.ui_stale_edit_review_dialog_007)).performClick()
        compose.runOnIdle { assertEquals(1, dismissed); assertEquals(0, kept); assertEquals(0, usedSaved) }
    }
    @Test fun keepDraftRequiresExplicitActionAndDoesNotUseSavedVersion() {
        show(true)
        compose.onNodeWithText(label(R.string.ui_stale_edit_review_dialog_008)).performClick()
        compose.runOnIdle { assertEquals(1, kept); assertEquals(0, usedSaved); assertEquals(0, dismissed) }
    }
    @Test fun useSavedRequiresExplicitActionAndDoesNotKeepDraft() {
        show(true)
        compose.onNodeWithText(label(R.string.ui_stale_edit_review_dialog_009)).performClick()
        compose.runOnIdle { assertEquals(0, kept); assertEquals(1, usedSaved); assertEquals(0, dismissed) }
    }
    @Test fun doctorReviewShowsChangeBetweenTwoUnavailableSupervisors() {
        val existing = Doctor(id = "resident", fullName = "د. أرز شجرة", firstName = "أرز", lastName = "شجرة",
            gender = Gender.MALE, clinicalRole = ClinicalRole.RESIDENT,
            extraOptions = DoctorOptions.from(emptySet()).withTeamSupervisor("missing-first"))
        val saved = existing.copy(extraOptions = existing.options.withTeamSupervisor("missing-second"))
        compose.setContent { MaterialTheme {
            AddEditDoctorDialog(existing, onConfirm = { _, draft, reject ->
                assertEquals(existing.teamSupervisorId, draft.teamSupervisorId)
                reject(saved)
            }, onDismiss = {}, doctors = emptyList())
        } }
        compose.onNodeWithText(label(R.string.ui_save)).performClick()
        compose.onNodeWithText(label(R.string.doctor_supervisor_assignment_changed), substring = true).assertExists()
        compose.onAllNodesWithText(label(R.string.doctor_supervisor_unavailable), substring = true).assertCountEquals(2)
        compose.onNodeWithText("missing-first", substring = true).assertDoesNotExist()
        compose.onNodeWithText("missing-second", substring = true).assertDoesNotExist()
    }
}
