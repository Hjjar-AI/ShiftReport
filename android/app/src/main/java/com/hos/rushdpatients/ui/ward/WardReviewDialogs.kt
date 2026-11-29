package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.ui.components.AppText

import com.hos.rushdpatients.ui.components.AppAlertDialog
import com.hos.rushdpatients.ui.components.AppLoadingSize
import com.hos.rushdpatients.ui.components.AppLoadingState
import com.hos.rushdpatients.ui.components.AppNotice
import com.hos.rushdpatients.ui.components.NoticeKind
import com.hos.rushdpatients.ui.components.uiNumber
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import com.hos.rushdpatients.ui.components.AppActionLabel
import com.hos.rushdpatients.ui.components.UiAction
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.components.AppTextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.hos.rushdpatients.ui.components.appDialogBody
import com.hos.rushdpatients.data.model.Patient

@Composable
internal fun PatientRecycleBinDialog(
    patients: List<Patient>,
    readOnly: Boolean,
    onRestore: (Patient) -> Unit,
    onDismiss: () -> Unit,
    automaticCleanup: Boolean = true,
    loading: Boolean = false,
    loadFailed: Boolean = false,
    onRetry: (() -> Unit)? = null
) {
    val uiText = rememberUiStrings()
    AppAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        title = { AppText(uiText(R.string.ui_ward_review_dialogs_009),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start) },
        text = {
            Column(Modifier.fillMaxWidth().appDialogBody(),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                if (automaticCleanup) AppText(uiText(R.string.recycle_bin_retention),
                    style = MaterialTheme.typography.bodySmall)
                if (loading) {
                    AppLoadingState(uiText(R.string.recycle_bin_loading), size = AppLoadingSize.SECTION)
                } else if (loadFailed) {
                    AppNotice(uiText(R.string.recycle_bin_load_failed), kind = NoticeKind.ERROR,
                        actionLabel = onRetry?.let { uiText(R.string.ui_retry) }, onAction = onRetry)
                } else if (patients.isEmpty()) {
                    AppText(uiText(R.string.ui_ward_review_dialogs_010),
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                        items(patients, key = { it.id }) { patient ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    AppText(patient.displayName, style = MaterialTheme.typography.bodyMedium)
                                    AppText(
                                        uiNumber(patient.admittanceNumber),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!readOnly) {
                                    AppTextButton(onClick = { onRestore(patient) }) {
                                        AppActionLabel(UiAction.RESTORE)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(onClick = onDismiss) { AppText(uiText(R.string.ui_close)) }
        }
    )
}
