package com.hos.rushdpatients.ui.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.hos.rushdpatients.R
import com.hos.rushdpatients.domain.report.DeliveryResolution
import com.hos.rushdpatients.domain.report.DeliveryStatus
import com.hos.rushdpatients.domain.report.ReportDeliveryRecord
import com.hos.rushdpatients.ui.components.*
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.theme.Tone
import com.hos.rushdpatients.ui.theme.toneColors
import java.time.Instant

/** Receipt decisions and their exact-artifact checks remain with the workspace/controller. */
@Composable
internal fun ReportDeliveryLogDialog(
    records: List<ReportDeliveryRecord>, busy: Boolean,
    onResolveDelivery: (ReportDeliveryRecord, DeliveryResolution) -> Unit,
    onAllowCopy: (ReportDeliveryRecord) -> Unit, onDismiss: () -> Unit
) {
    val uiText = rememberUiStrings()
    AppAlertDialog(onDismissRequest = onDismiss, title = { AppText(uiText(R.string.ui_report_preview_screen_081)) }, text = {
        Column(Modifier.appDialogBody().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
            ReportDeliveryLogContent(records, busy, onResolveDelivery, onAllowCopy)
        }
    }, confirmButton = { AppTextButton(onClick = onDismiss) { AppText(uiText(R.string.ui_close)) } })
}

/** Shared by the side-menu history page and contextual recovery dialogs. */
@Composable
internal fun ReportDeliveryLogContent(
    records: List<ReportDeliveryRecord>, busy: Boolean,
    onResolveDelivery: (ReportDeliveryRecord, DeliveryResolution) -> Unit,
    onAllowCopy: (ReportDeliveryRecord) -> Unit
) {
    val uiText = rememberUiStrings()
    AppText(uiText(R.string.ui_report_preview_screen_082))
    if (records.isEmpty()) AppText(uiText(R.string.ui_report_preview_screen_083))
    records.asReversed().forEach { row ->
        val (label, tone) = when (row.status) {
            DeliveryStatus.UNKNOWN_COPY_ALLOWED -> R.string.delivery_uncertain_copy_allowed to Tone.WARNING
            DeliveryStatus.UNKNOWN -> R.string.ui_report_preview_screen_084 to Tone.WARNING
            DeliveryStatus.SENT -> R.string.ui_report_preview_screen_085 to Tone.SUCCESS
            DeliveryStatus.NOT_SENT -> R.string.ui_report_preview_screen_086 to Tone.URGENT
        }
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(UiSpacing.small), verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                AppText("${row.label} • ${row.format}")
                AppChip(text = uiText(label), colors = toneColors(tone))
                AppText(uiDateTime(Instant.ofEpochMilli(row.at), "yyyy-MM-dd HH:mm:ss"),
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
                when (row.status) {
                    DeliveryStatus.UNKNOWN, DeliveryStatus.UNKNOWN_COPY_ALLOWED ->
                        DeliveryQuestion(row, !busy, onResolveDelivery)
                    DeliveryStatus.SENT -> {
                        AppText(uiText(R.string.ui_report_preview_screen_092), style = MaterialTheme.typography.bodySmall)
                        AppOutlinedButton(onClick = { onAllowCopy(row) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            AppText(uiText(R.string.ui_report_preview_screen_089))
                        }
                    }
                    DeliveryStatus.NOT_SENT -> Unit
                }
            }
        }
    }
}

@Composable
internal fun ReportDeliveryDecisionDialog(
    row: ReportDeliveryRecord, decision: DeliveryResolution, busy: Boolean,
    onConfirm: () -> Unit, onDismiss: () -> Unit
) {
    val uiText = rememberUiStrings()
    val instruction = when (decision) {
        DeliveryResolution.RECEIVED -> uiText(R.string.ui_report_preview_screen_090)
        DeliveryResolution.NOT_RECEIVED -> uiText(R.string.ui_report_preview_screen_091)
        DeliveryResolution.ALLOW_COPY -> uiText(R.string.ui_report_preview_screen_092)
    }
    AppAlertDialog(onDismissRequest = onDismiss, title = { AppText(uiText(R.string.ui_report_preview_screen_093)) },
        text = { AppText(row.label + "\n" + instruction) },
        confirmButton = { AppButton(onClick = onConfirm, enabled = !busy) { AppText(uiText(R.string.ui_report_preview_screen_094)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { AppText(uiText(R.string.ui_cancel)) } })
}

@Composable
internal fun DeliveryQuestion(row: ReportDeliveryRecord, enabled: Boolean,
    resolve: (ReportDeliveryRecord, DeliveryResolution) -> Unit) {
    val uiText = rememberUiStrings()
    AppText(uiText(R.string.delivery_inline_question))
    AppButton(style = AppButtonStyle.TONAL, modifier = Modifier.fillMaxWidth(),
        onClick = { resolve(row, DeliveryResolution.RECEIVED) }, enabled = enabled) {
        AppText(uiText(R.string.delivery_received_explicit))
    }
    AppButton(style = AppButtonStyle.TONAL, modifier = Modifier.fillMaxWidth(),
        onClick = { resolve(row, DeliveryResolution.NOT_RECEIVED) }, enabled = enabled) {
        AppText(uiText(R.string.delivery_not_received_explicit))
    }
    if (row.status == DeliveryStatus.UNKNOWN) {
        AppButton(style = AppButtonStyle.TONAL, modifier = Modifier.fillMaxWidth(),
            onClick = { resolve(row, DeliveryResolution.ALLOW_COPY) }, enabled = enabled) {
            AppText(uiText(R.string.delivery_allow_copy_explicit))
        }
    }
}
