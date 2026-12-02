package com.hos.rushdpatients.ui.ward

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PatientEditorInteractionTest {
    @get:Rule val compose = createComposeRule()
    private fun label(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private fun patient() = Patient(id = "synthetic", name = "شاي", admittanceNumber = "1",
        admittanceDate = LocalDate.now(), birthDate = LocalDate.of(1990, 1, 1), initialDiagnosis = "تشخيص تجريبي",
        treatmentPlan = "خطة تجريبية", followUp = "متابعة تجريبية", tasks = listOf(PatientTask("t", "فحص تجريبي")))
    @Test fun realSavePreservesLabsAndStructuredTasksInRtlEditor() {
        val patient = patient()
        val store = PatientFormStateStore()
        var saved: Patient? = null
        compose.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MaterialTheme { PatientFormDialog("تعديل تجريبي", patient, stateStore = store, doctors = emptyList(),
                saving = false, onConfirm = { saved = it }, onDismiss = {}) }
        } }
        compose.runOnIdle { store.obtain(patient, null).labGroups = listOf(PatientLabGroup("pending", results = "نتيجة غير محفوظة")) }
        compose.onNodeWithText(label(R.string.ui_save)).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(requireNotNull(saved).labs.contains("نتيجة غير محفوظة"))
            assertEquals(patient.tasks, saved?.tasks)
            assertEquals(patient.id, saved?.id)
        }
    }
    @Test fun savingDisablesBothFooterActionsAtLargeFont() {
        var fontScale by mutableFloatStateOf(1f)
        var showEditor by mutableStateOf(true)
        val title = "تعديل تجريبي"
        compose.setContent { val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { if (showEditor) PatientFormDialog(title, patient(), doctors = emptyList(), saving = true,
                    onConfirm = { fail("Save while busy") }, onDismiss = { fail("Dismiss while busy") }) }
            }
        }
        val titleNode = compose.onNodeWithText(title, useUnmergedTree = true)
        val normalHeight = titleNode.fetchSemanticsNode().boundsInRoot.height
        // Appearance changes happen outside the editor. Dispose the old popup before
        // changing density; hot relocation of its movable content crashes the pinned runtime.
        compose.runOnIdle { showEditor = false }
        compose.waitForIdle()
        titleNode.assertDoesNotExist()
        compose.runOnIdle { fontScale = 1.6f }
        compose.waitForIdle()
        compose.runOnIdle { showEditor = true }
        var phase = "font"
        try {
            compose.waitUntil(10000) {
                // Density changes can briefly detach the dialog's separate semantics root.
                runCatching { titleNode.fetchSemanticsNode().boundsInRoot.height > normalHeight * 1.25f }
                    .getOrDefault(false)
            }
            phase = "save"
            compose.onNodeWithText(label(R.string.ui_patient_form_dialog_036)).assertIsDisplayed().assertIsNotEnabled()
            phase = "cancel"
            compose.onNodeWithText(label(R.string.ui_cancel)).assertIsDisplayed().assertIsNotEnabled()
            phase = "complete"
        } finally {
            val largeHeight = runCatching { titleNode.fetchSemanticsNode().boundsInRoot.height }.getOrDefault(-1f)
            android.util.Log.i("ShiftReportVerification", "editor_font phase=$phase normal=$normalHeight large=$largeHeight")
        }
    }
    @Test fun emptyAddDiagnosisShowsArabicExampleForTheSelectedType() {
        compose.setContent { MaterialTheme {
            PatientFormDialog("إضافة تجريبية", null, doctors = emptyList(), saving = false,
                onConfirm = { fail("Unexpected save") }, onDismiss = {})
        } }
        val field = compose.onNode(hasSetTextAction() and hasText(label(R.string.ui_patient_form_dialog_006)))
        val examples = listOf(
            R.string.ui_label_diagnosis_type_001 to "على سبيل المثال، ذهان، ثنائي القطب",
            R.string.ui_label_diagnosis_type_002 to "على سبيل المثال، ذهان محدث بالمادة، اضطراب استخدام منشطات",
            R.string.ui_label_diagnosis_type_003 to "على سبيل المثال، فصام + اضطراب استخدام الكحول"
        )
        for ((type, example) in examples) {
            compose.onNodeWithText(label(type)).performScrollTo().performClick()
            field.performScrollTo().performClick()
            compose.waitUntil(10000) {
                runCatching { compose.onNodeWithText(example, useUnmergedTree = true).assertIsDisplayed() }
                    .isSuccess
            }
            compose.onNodeWithText(example, useUnmergedTree = true).assertIsDisplayed()
        }
        field.performTextReplacement("تشخيص مكتوب")
        compose.onNodeWithText(examples.last().second, useUnmergedTree = true).assertDoesNotExist()
        field.assertTextContains("تشخيص مكتوب")
        compose.onNodeWithText(label(R.string.ui_cancel)).assertIsDisplayed()
    }
    @Test fun taskCheckboxChangesOnlyDraftCompletionAndNeverCreatesActorMetadata() {
        var tasks by mutableStateOf(listOf(PatientTask("t", "فحص تجريبي")))
        val form = PatientFormState(null, null)
        compose.setContent { MaterialTheme { PatientTaskEditor(tasks, true, formState = form, onChange = { tasks = it }) } }
        compose.onNode(isToggleable()).performClick()
        compose.runOnIdle {
            assertTrue(tasks.single().done)
            assertNull(tasks.single().completedByDoctorId)
            assertNull(tasks.single().completedAtEpochMillis)
        }
    }
    @Test fun delayedDraftCallbackForPreviousPatientCannotReplaceCurrentEditor() {
        var current by mutableStateOf(patient())
        val callbacks = mutableMapOf<String, (Result<PatientDraft?>) -> Unit>()
        var saved: Patient? = null
        compose.setContent { MaterialTheme {
            EditPatientDialog(current, emptyList(), onConfirm = { value, _ -> saved = value }, onDismiss = {},
                onLoadDraft = { id, done -> callbacks[id] = done })
        } }
        compose.runOnIdle { assertTrue(callbacks.containsKey("synthetic")); current = patient().copy(id = "coffee", name = "قهوة") }
        compose.runOnIdle { callbacks.getValue("coffee")(Result.success(PatientDraft(name = "قهوة", labDraft = "current draft"))) }
        compose.runOnIdle { callbacks.getValue("synthetic")(Result.success(PatientDraft(name = "شاي", labDraft = "obsolete result"))) }
        compose.onNodeWithText(label(R.string.ui_save)).performClick()
        compose.runOnIdle {
            assertEquals("coffee", saved?.id)
            assertEquals("قهوة", saved?.name)
            assertEquals("current draft", saved?.labs)
        }
    }
    @Test fun taskAccessibilityNamesAndToggleStateFollowCompletionAndBusyState() {
        var tasks by mutableStateOf(listOf(PatientTask("t", "فحص تجريبي")))
        var enabled by mutableStateOf(true)
        val form = PatientFormState(null, null)
        compose.setContent { MaterialTheme { PatientTaskEditor(tasks, enabled, formState = form, onChange = { tasks = it }) } }
        val pending = label(R.string.ui_patient_task_editor_009) + "فحص تجريبي"
        val completed = label(R.string.ui_patient_task_editor_008) + "فحص تجريبي"
        compose.onNodeWithContentDescription(pending).assertIsOff().assertIsEnabled().performClick()
        compose.onNodeWithContentDescription(completed).assertIsOn()
        compose.onNodeWithContentDescription(pending).assertDoesNotExist()
        compose.runOnIdle { enabled = false }
        compose.onNodeWithContentDescription(completed).assertIsNotEnabled()
    }


    @Test fun failedDraftReadCannotAutosaveOrDiscardBeforeSuccessfulRetry() {
        var reads = 0
        var autosaves = 0
        var discards = 0
        compose.setContent { MaterialTheme {
            EditPatientDialog(patient(), emptyList(), onConfirm = { _, _ -> fail("Save before load") }, onDismiss = {},
                onLoadDraft = { _, done ->
                    reads++
                    if (reads == 1) done(Result.failure(IllegalStateException("synthetic unreadable draft")))
                    else done(Result.success(PatientDraft(name = "شاي", labDraft = "retained labs")))
                }, onDraftChanged = { _, _ -> autosaves++ }, onDiscardDraft = { discards++ })
        } }
        compose.onNodeWithText(label(R.string.patient_draft_recovery_failed)).assertIsDisplayed()
        compose.onNodeWithText(label(R.string.ui_save)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, autosaves); assertEquals(0, discards) }
        compose.onNodeWithText(label(R.string.ui_retry)).performClick()
        compose.onNodeWithText(label(R.string.ui_save)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, reads); assertEquals(0, discards) }
    }

}
