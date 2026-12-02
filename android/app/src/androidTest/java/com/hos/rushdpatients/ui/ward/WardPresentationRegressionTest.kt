package com.hos.rushdpatients.ui.ward

import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hos.rushdpatients.R
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.domain.sort.GroupByMode
import com.hos.rushdpatients.domain.sort.SortField
import com.hos.rushdpatients.domain.sort.SortSpec
import com.hos.rushdpatients.domain.sort.SortSpecCodec
import com.hos.rushdpatients.testutil.ProductionUiFixture
import com.hos.rushdpatients.ui.navigation.Routes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/** Shared production workspace, disposable database and intercepted transport. */
@RunWith(AndroidJUnit4::class)
class WardPresentationRegressionTest : ProductionUiFixture() {
    @get:Rule val compose = createEmptyComposeRule()
    private fun label(id: Int, vararg args: Any) = client.context.getString(id, *args)
    private fun start() {
        runBlocking { client.settings.put(AppConstants.SETTING_GROUP_BY_MODE, GroupByMode.NONE.name) }
        launch()
        compose.waitUntil(15000) { route == Routes.WARD && !ward.state.value.loading }
        compose.waitForIdle()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assertIsNotDisplayed()
    }
    private fun bulk(expand: Boolean) {
        compose.onNodeWithContentDescription(label(if (expand) R.string.ui_ward_navigation_chrome_006
            else R.string.ui_ward_navigation_chrome_005)).performClick()
        compose.waitUntil(10000) { ward.state.value.patientDetailsExpanded == expand }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(label(if (expand) R.string.ui_patient_card_027
            else R.string.ui_patient_card_028)).assertExists()
    }
    private fun assertWardPixels() {
        val heading = compose.onNodeWithText(label(R.string.ui_ward_navigation_chrome_001,
            ward.state.value.patients.size.toString())).fetchSemanticsNode().boundsInWindow
        // Semantics can be placed even when the window is blank. Verify real pixels too.
        compose.waitUntil(15000) {
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                ?: return@waitUntil false
            try {
                val left = heading.left.roundToInt().coerceIn(0, bitmap.width)
                val right = heading.right.roundToInt().coerceIn(left, bitmap.width)
                val top = heading.top.roundToInt().coerceIn(0, bitmap.height)
                val bottom = heading.bottom.roundToInt().coerceIn(top, bitmap.height)
                val histogram = IntArray(16)
                for (y in top until bottom) for (x in left until right) {
                    val pixel = bitmap.getPixel(x, y)
                    val luminance = (54 * Color.red(pixel) + 183 * Color.green(pixel) + 19 * Color.blue(pixel)) shr 8
                    histogram[luminance / 16]++
                }
                val background = histogram.indices.maxBy { histogram[it] }
                val contrast = histogram.indices.filter { kotlin.math.abs(it - background) >= 3 }.sumOf { histogram[it] }
                contrast >= maxOf(12, (right - left) * (bottom - top) / 200)
            } finally { bitmap.recycle() }
        }
    }
    @Test fun wardStartupOverridesAnOldSortOnceAndRetainsLaterManualChoice() {
        // The 360dp fixture fills the drawer's maximum width, leaving no scrim.
        // Exercise navigation against the real hosted viewport instead.
        nativeWindow = true
        runBlocking {
            client.settings.putBoolean(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED, true)
            client.shifts.updateSortSpec("today", SortSpecCodec.encode(SortSpec.SUPERVISOR))
        }
        start()
        compose.onNodeWithTag("ward_render_ready").assertExists()
        assertWardPixels()
        assertEquals(SortSpec.DEFAULT, ward.state.value.sortSpec)
        assertEquals(SortSpecCodec.encode(SortSpec.DEFAULT), runBlocking { client.shifts.getById("today")?.sortSpecJson })
        assertEquals("sex_then_name", runBlocking { client.settings.get(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED) })

        runBlocking { client.wardMutations.setShiftSort("today", SortSpecCodec.encode(SortSpec.EMPTY), null) }
        compose.waitUntil(10000) { ward.state.value.sortSpec == SortSpec.EMPTY }
        recreateActivity()
        compose.waitUntil(15000) { route == Routes.WARD && !ward.state.value.loading }
        compose.waitForIdle()
        compose.onNodeWithTag("ward_render_ready").assertExists()
        val drawer = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
        drawer.assertIsNotDisplayed()
        assertWardPixels()
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_004)).performClick()
        compose.waitForIdle()
        drawer.assertIsDisplayed()
        recreateActivity()
        compose.waitUntil(15000) { route == Routes.WARD && !ward.state.value.loading }
        compose.waitForIdle()
        compose.onNodeWithTag("ward_render_ready").assertExists()
        drawer.assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        compose.waitForIdle()
        drawer.assertIsNotDisplayed()
        assertWardPixels()
        compose.onNodeWithContentDescription(label(R.string.ui_ward_navigation_chrome_004)).performClick()
        compose.waitForIdle()
        val scrim = compose.onNodeWithContentDescription(label(R.string.ui_close))
        val drawerBounds = drawer.fetchSemanticsNode().boundsInRoot
        val scrimBounds = scrim.fetchSemanticsNode().boundsInRoot
        android.util.Log.i("ShiftReportVerification", "drawer_geometry drawerLeft=${drawerBounds.left}" +
            " drawerRight=${drawerBounds.right} scrimLeft=${scrimBounds.left} scrimRight=${scrimBounds.right}")
        val uncoveredWidth = drawerBounds.left - scrimBounds.left
        assertTrue("RTL drawer must leave an exposed scrim", uncoveredWidth > 0f)
        // Tap the middle of the exposed area, clear of the native screen-edge gesture.
        scrim.performTouchInput {
            click(Offset(uncoveredWidth / 2f, height / 2f))
        }
        compose.waitUntil(10000) { runCatching { drawer.assertIsNotDisplayed() }.isSuccess }
        drawer.assertIsNotDisplayed()
        compose.onNodeWithTag("ward_render_ready").performTouchInput {
            swipe(Offset(width - 1f, height / 2f), Offset(width / 5f, height / 2f), durationMillis = 400)
        }
        compose.waitForIdle()
        drawer.assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        compose.waitForIdle()
        drawer.assertIsNotDisplayed()
        assertWardPixels()
        assertEquals(SortSpec.EMPTY, ward.state.value.sortSpec)
        assertEquals(SortSpecCodec.encode(SortSpec.EMPTY), runBlocking { client.shifts.getById("today")?.sortSpecJson })
    }
    @Test fun dragIsDiscardedOnCancelAndAccessibleMoveSavesFromWardOptions() {
        start()
        val openOptions = compose.onNodeWithContentDescription(label(R.string.ui_ward_patient_list_controls_004), substring = true)
        val name = compose.onNodeWithContentDescription(label(R.string.sort_reorder_field, label(R.string.ui_edit_patient_dialog_009)))
        val gender = compose.onNodeWithContentDescription(label(R.string.sort_reorder_field, label(R.string.ui_patient_demographic_fields_010)))
        val save = compose.onNodeWithText(label(R.string.ui_sort_sheet_009))
        openOptions.performClick()
        compose.onNodeWithText(label(R.string.ui_ward_patient_list_controls_010)).assertIsDisplayed()
        compose.onNodeWithText("التصفية").assertDoesNotExist()
        compose.onNodeWithText("البطاقات").assertDoesNotExist()
        save.assertIsNotEnabled()
        val displacement = gender.fetchSemanticsNode().boundsInRoot.center.y - name.fetchSemanticsNode().boundsInRoot.center.y
        assertTrue(displacement < 0)
        // Cross the row midpoint even after the recognizer consumes touch slop.
        name.performTouchInput { swipe(center, center + Offset(0f, displacement - height / 2f), durationMillis = 450) }
        save.assertIsEnabled()
        assertTrue(name.fetchSemanticsNode().boundsInRoot.center.y < gender.fetchSemanticsNode().boundsInRoot.center.y)
        compose.onNodeWithText(label(R.string.ui_cancel)).performClick()
        assertEquals(SortSpec.DEFAULT, ward.state.value.sortSpec)

        openOptions.performClick()
        save.assertIsNotEnabled()
        val move = name.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == label(R.string.sort_move_up) }
        compose.runOnIdle { assertTrue(move.action()) }
        save.assertIsEnabled().performClick()
        compose.waitUntil(10000) { ward.state.value.sortSpec.levels.firstOrNull()?.field == SortField.NAME }
        assertEquals(listOf(SortField.NAME, SortField.GENDER),
            ward.state.value.sortSpec.levels.map { it.field })
    }
    @Test fun repeatedBulkExpansionAndCollapseSurviveRecreationWithoutChangingPatients() {
        start()
        val before = runBlocking { client.patients.getForShift("today") }
        repeat(3) { bulk(true); bulk(false) }
        recreateActivity()
        compose.waitUntil(15000) { route == Routes.WARD && !ward.state.value.loading }
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_028)).assertExists()
        bulk(true)
        recreateActivity()
        compose.waitUntil(15000) { route == Routes.WARD && !ward.state.value.loading }
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_027)).assertExists()
        bulk(false)
        assertEquals(before, runBlocking { client.patients.getForShift("today") })
        assertTrue(server.deliveredTexts.isEmpty())
    }
    @Test fun bulkCollapseClearsAnIndividualOverrideAndNextExpansionWorks() {
        start()
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_028)).performClick()
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_027)).assertExists()
        bulk(false)
        bulk(true)
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_027)).performClick()
        compose.onNodeWithContentDescription(label(R.string.ui_patient_card_028)).assertExists()
        bulk(true)
        bulk(false)
    }
    @Test fun floatingBackToTopAppearsAtSeventhPatientAndReturnsToStart() {
        runBlocking {
            val sample = requireNotNull(client.patients.getById("tea"))
            client.patients.upsertAll((1..30).map { sample.copy(id = "tea-$it", name = "شاي $it", sortOrder = it) }, "today")
        }
        start()
        val top = label(R.string.ui_back_to_top)
        compose.onNodeWithContentDescription(top).assertDoesNotExist()
        // Index 0 is the ward header; 6 is the sixth patient, 7 is the seventh.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        compose.onNodeWithContentDescription(top).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        compose.onNodeWithContentDescription(top).assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(top).assertDoesNotExist()
        compose.onNodeWithText("1 • شاي").assertIsDisplayed()
    }
}
