package com.hos.rushdpatients.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.junit.Assert.*
import org.junit.Test

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.hos.rushdpatients.R
import com.hos.rushdpatients.domain.report.DeliveryResolution
import com.hos.rushdpatients.domain.report.DeliveryStatus
import com.hos.rushdpatients.domain.report.ReportDeliveryRecord
import com.hos.rushdpatients.ui.report.ReportDeliveryDecisionDialog
import com.hos.rushdpatients.ui.report.ReportDeliveryLogDialog
import org.junit.Rule

@RunWith(AndroidJUnit4::class)
class ReportSendConfirmationTest {
    @get:Rule val compose = createComposeRule()
    private fun label(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private var pdfOnly by mutableStateOf(false)
    private fun show(enabled: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { ReportSendConfirmation(listOf("وجهة تجريبية"), if (pdfOnly) "PDF" else "نص", 1, enabled,
                    onConfirm = onConfirm, onDismiss = onDismiss, pdfOnly = pdfOnly) }
            }
        }
    }
    @Test fun publicationNeedsExplicitEnabledConfirmation() {
        var confirmed = false
        show(true, { confirmed = true }, {})
        compose.onNodeWithText("وجهة تجريبية", substring = true).assertExists()
        compose.runOnIdle { assertFalse(confirmed) }
        for (pdf in listOf(false, true)) {
            compose.runOnIdle { pdfOnly = pdf; confirmed = false }
            val resource = if (pdf) R.string.ward_save_pdf_online else R.string.ui_report_send_confirmation_008
            val expected = if (pdf) "حفظها شبكيا وإرسال PDF" else "حفظها شبكيا وإرسال التقرير"
            assertEquals(expected, label(resource))
            compose.onNode(hasText(expected) and hasClickAction().not() and hasAnyAncestor(isDialog())).assertExists()
            compose.runOnIdle { assertFalse(confirmed) }
            compose.onNode(hasText(expected) and hasClickAction()).performClick()
            compose.runOnIdle { assertTrue(confirmed) }
        }
    }
    @Test fun unavailableSendCannotInvokeConfirmationAndCancelRemainsAvailable() {
        var confirmations = 0
        var dismissed = false
        show(false, { confirmations++ }, { dismissed = true })
        for (pdf in listOf(false, true)) {
            compose.runOnIdle { pdfOnly = pdf }
            val resource = if (pdf) R.string.ward_save_pdf_online else R.string.ui_report_send_confirmation_008
            compose.onNode(hasText(label(resource)) and hasClickAction()).assertIsNotEnabled()
            compose.runOnIdle { assertEquals(0, confirmations) }
        }
        compose.onNodeWithText(label(R.string.ui_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, confirmations); assertTrue(dismissed) }
    }
    @Test fun receiptCardsLabelNewestFirstAndExtraCopyNeedsSeparateConfirmation() {
        val sent = ReportDeliveryRecord("sent", "ward", "general", "artifact", "وجهة أولى", "PDF", "doctor",
            at = 1000, status = DeliveryStatus.SENT)
        val uncertain = sent.copy(id = "uncertain", label = "وجهة ثانية", at = 2000, status = DeliveryStatus.UNKNOWN)
        var allowCopy by mutableStateOf<ReportDeliveryRecord?>(null)
        var confirmed: ReportDeliveryRecord? = null
        compose.setContent { MaterialTheme {
            val current = allowCopy
            if (current == null) ReportDeliveryLogDialog(listOf(sent, uncertain), false,
                onResolveDelivery = { _, _ -> fail("Unexpected receipt resolution") },
                onAllowCopy = { allowCopy = it }, onDismiss = {})
            else ReportDeliveryDecisionDialog(current, DeliveryResolution.ALLOW_COPY, false,
                onConfirm = { confirmed = current }, onDismiss = { allowCopy = null })
        } }
        val unknownStatus = compose.onNodeWithText(label(R.string.ui_report_preview_screen_084))
        val sentStatus = compose.onNodeWithText(label(R.string.ui_report_preview_screen_085))
        assertTrue(unknownStatus.getUnclippedBoundsInRoot().top < sentStatus.getUnclippedBoundsInRoot().top)
        val extraCopy = compose.onAllNodesWithText(label(R.string.ui_report_preview_screen_089))[1]
        extraCopy.performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(sent, allowCopy); assertNull(confirmed) }
        compose.onNodeWithText(label(R.string.ui_cancel)).performClick()
        compose.runOnIdle { assertNull(allowCopy); assertNull(confirmed) }
        extraCopy.performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.ui_report_preview_screen_094)).performClick()
        compose.runOnIdle { assertEquals(sent, confirmed) }
    }
}
