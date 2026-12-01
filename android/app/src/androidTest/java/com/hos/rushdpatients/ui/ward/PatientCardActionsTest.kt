package com.hos.rushdpatients.ui.ward

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.Gender
import com.hos.rushdpatients.data.model.Patient
import com.hos.rushdpatients.ui.theme.RushdPatientsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PatientCardActionsTest {
    @get:Rule val compose = createComposeRule()
    private fun label(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private var expanded by mutableStateOf(true)
    private var edits = 0
    private var scale by mutableFloatStateOf(1f)
    private var shownPatient by mutableStateOf(Patient(name = "شاي", initialDiagnosis = "تشخيص توضيحي",
        treatmentPlan = "خطة توضيحية", labs = "نتيجة توضيحية"))
    private fun show(readOnly: Boolean) {
        val actions = PatientCardActions({}, {}, { edits++ }, {}, {}, {}, {}, { expanded = !expanded })
        compose.setContent { RushdPatientsTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale),
                LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    PatientCard(PatientCardState(shownPatient, expanded = expanded, readOnly = readOnly), actions)
                }
            }
        } }
    }
    private fun verifyParagraphAlignment(text: String, directions: List<ResolvedTextDirection>) {
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse("Clinical text must not be truncated", layout.hasVisualOverflow)
        assertTrue("Fixture must actually wrap", layout.lineCount > directions.size)
        var start = 0
        text.split('\n').forEachIndexed { paragraph, value ->
            val first = layout.getLineForOffset(start)
            val last = layout.getLineForOffset(start + value.lastIndex)
            for (line in first..last) {
                val direction = directions[paragraph]
                assertEquals("Paragraph direction changed on wrapped line $line", direction,
                    layout.getParagraphDirection(layout.getLineStart(line)))
                if (direction == ResolvedTextDirection.Ltr) assertEquals(0f, layout.getLineLeft(line), 1f)
                else assertEquals(layout.size.width.toFloat(), layout.getLineRight(line), 1f)
            }
            start += value.length + 1
        }
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("Text shrank into a narrow right-side block", bounds.right - bounds.left >= 280.dp)
    }
    @Test fun expandedCardOmitsFullFileKeepsEditAndExpansion() {
        show(false)
        compose.onNodeWithText(label(R.string.ui_ui_action_002)).assertDoesNotExist()
        val diagnosisHeading = label(R.string.ui_patient_card_024) + " • " + shownPatient.diagnosisType.arabicLabel
        compose.onAllNodesWithText(diagnosisHeading, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText(shownPatient.diagnosisType.arabicLabel, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.ui_ward_form_dialog_001)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, edits) }
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_027)).performScrollTo().performClick()
        compose.runOnIdle { assertFalse(expanded) }
        compose.onNodeWithText(diagnosisHeading, useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithText(shownPatient.diagnosisType.arabicLabel, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_028)).performClick()
        compose.runOnIdle { assertTrue(expanded) }
        compose.onNodeWithText("خطة توضيحية").assertExists()
        compose.runOnIdle { shownPatient = shownPatient.copy(initialDiagnosis = "") }
        compose.onNodeWithText(diagnosisHeading, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("تشخيص توضيحي", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(shownPatient.diagnosisType.arabicLabel, useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithText("", useUnmergedTree = true).assertCountEquals(0)
    }
    @Test fun readOnlyExpandedCardHasNoEditOrFullFileAction() {
        val treatment = "Dose (5 mg) " + "متابعة ".repeat(18).trimEnd() + "\n" +
            "مراجعة " + "English (5 mg) ".repeat(14).trimEnd() + "\n(12) Review\n(12) مراجعة"
        val labs = "Na 140 " + "نتيجة ".repeat(18).trimEnd() + "\n" +
            "مراجعة " + "Hb (12.5) ".repeat(14).trimEnd() + "\n138 / 4.1\n(12) مراجعة"
        shownPatient = shownPatient.copy(treatmentPlan = treatment, labs = labs)
        show(true)
        compose.onNodeWithText(label(R.string.ui_ui_action_002)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.ui_ward_form_dialog_001)).assertDoesNotExist()
        val directions = listOf(ResolvedTextDirection.Ltr, ResolvedTextDirection.Rtl,
            ResolvedTextDirection.Ltr, ResolvedTextDirection.Rtl)
        for (fontScale in listOf(1f, 1.6f)) {
            compose.runOnIdle { scale = fontScale }
            verifyParagraphAlignment(treatment, directions)
            verifyParagraphAlignment(labs, directions)
            val treatmentBounds = compose.onNodeWithText(treatment, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val labBounds = compose.onNodeWithText(labs, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals((treatmentBounds.right - treatmentBounds.left).value,
                (labBounds.right - labBounds.left).value, 1f)
        }
        compose.runOnIdle { assertEquals(0, edits) }
    }
    @Test fun admissionNumberIsBelowCompanionDetailsAndOmittedWhenEmptyInBothCardStates() {
        var patient by mutableStateOf(Patient(name = "شاي", gender = Gender.FEMALE, birthDate = LocalDate.of(1990, 1, 1),
            admittanceNumber = "١٢", hasCompanion = true, initialDiagnosis = "تشخيص توضيحي"))
        val expected = label(R.string.ui_female) + label(R.string.ui_patient_identity_004, "36") +
            " • " + label(R.string.ui_patient_card_021)
        val admission = label(R.string.ui_patient_identity_003, "12")
        compose.setContent { RushdPatientsTheme {
            CompositionLocalProvider(LocalWardDayLabel provides LocalDate.of(2026, 1, 1)) {
                PatientCard(PatientCardState(patient, expanded = expanded), PatientCardActions.None)
            }
        } }
        for (cardExpanded in listOf(true, false)) {
            compose.runOnIdle { expanded = cardExpanded }
            val detailsNode = compose.onNodeWithText(expected, useUnmergedTree = true).assertIsDisplayed()
            val admissionNode = compose.onNodeWithText(admission, useUnmergedTree = true).assertIsDisplayed()
            assertTrue(admissionNode.fetchSemanticsNode().boundsInRoot.top >=
                detailsNode.fetchSemanticsNode().boundsInRoot.bottom)
            compose.onNodeWithText(label(R.string.ui_patient_card_021), useUnmergedTree = true).assertDoesNotExist()
        }
        compose.runOnIdle { patient = patient.copy(admittanceNumber = "") }
        for (cardExpanded in listOf(true, false)) {
            compose.runOnIdle { expanded = cardExpanded }
            compose.onNodeWithText(expected, useUnmergedTree = true).assertIsDisplayed()
            compose.onAllNodes(hasText(label(R.string.ui_patient_identity_003, "").trim(), substring = true),
                useUnmergedTree = true).assertCountEquals(0)
        }
    }
    @Test fun wardHeaderUsesDisplayDayInsteadOfStoredDateAndKeepsArabicFirstOnTheRight() {
        val stored = com.hos.rushdpatients.data.model.Shift(id = "ward", date = LocalDate.of(2020, 1, 1), doctorIds = emptyList())
        var displayDay by mutableStateOf(LocalDate.of(2026, 11, 29))
        compose.setContent { RushdPatientsTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f),
                LocalLayoutDirection provides LayoutDirection.Rtl, LocalWardDayLabel provides displayDay) {
                Column(Modifier.width(320.dp)) {
                    WardHeader(WardUiState(shift = stored, patients = listOf(Patient(name = "شاي"))),
                        viewMode = WardViewMode.ALL, patientDestination = true, anyCardsExpanded = false,
                        foldingFeature = null, showAddAction = false, showDeliveryNotice = false,
                        onMenu = {}, onToggleCards = {}, onAdd = {}, onSearch = {}, onWorkflow = {})
                }
            }
        } }
        val cases = listOf(
            java.time.LocalDateTime.of(2026, 11, 30, 0, 0) to "مناوبة الأحد • \u20662026-11-29\u2069",
            java.time.LocalDateTime.of(2026, 11, 30, 9, 29, 59) to "مناوبة الأحد • \u20662026-11-29\u2069",
            java.time.LocalDateTime.of(2026, 11, 30, 9, 30) to "مناوبة الاثنين • \u20662026-11-30\u2069")
        for ((now, expected) in cases) {
            compose.runOnIdle { displayDay = com.hos.rushdpatients.util.ShiftDate.current(now) }
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(expected, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse(layout.hasVisualOverflow)
            assertEquals(ResolvedTextDirection.Rtl, layout.getParagraphDirection(0))
            val dateStart = expected.indexOf("2026-")
            val dateEnd = dateStart + "2026-11-29".lastIndex
            for (part in Regex("[0-9]+").findAll(expected)) {
                val first = part.range.first
                val last = part.range.last
                assertEquals(layout.getLineForOffset(first), layout.getLineForOffset(last))
                assertTrue("Date digit groups must read left to right",
                    layout.getBoundingBox(first).left < layout.getBoundingBox(last).left)
            }
            if (layout.getLineForOffset(dateStart) == layout.getLineForOffset(dateEnd)) {
                assertTrue(layout.getBoundingBox(dateStart).left < layout.getBoundingBox(dateEnd).left)
            } else assertTrue(layout.getLineForOffset(dateStart) < layout.getLineForOffset(dateEnd))
            if (layout.getLineForOffset(0) == layout.getLineForOffset(dateStart)) {
                assertTrue("Arabic weekday must precede the date from the right",
                    layout.getBoundingBox(0).right > layout.getBoundingBox(dateStart).right)
            } else assertTrue(layout.getLineForOffset(0) < layout.getLineForOffset(dateStart))
            compose.onNodeWithText(stored.date.toString(), substring = true, useUnmergedTree = true).assertDoesNotExist()
        }
        compose.onNodeWithText("مناوبة الأحد • \u20662026-11-29\u2069", useUnmergedTree = true).assertDoesNotExist()
    }

}
