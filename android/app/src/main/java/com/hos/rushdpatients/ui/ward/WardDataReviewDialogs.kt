package com.hos.rushdpatients.ui.ward

import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.rememberUiStrings

import androidx.compose.runtime.Composable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import com.hos.rushdpatients.ui.components.AppAlertDialog
import com.hos.rushdpatients.ui.components.AppButton
import com.hos.rushdpatients.ui.components.AppText
import com.hos.rushdpatients.ui.components.AppTextButton
import com.hos.rushdpatients.ui.components.appDialogBody
import com.hos.rushdpatients.ui.components.ConfirmDialog

@Composable
internal fun WardDataReviewDialogs(state: WardUiState, viewModel: WardController,
    confirmLatest: Boolean,
    onDismissLatest: () -> Unit) {
    val uiText = rememberUiStrings()
    val dismissLatest = { onDismissLatest(); viewModel.dismissPublicationReview() }
    if (confirmLatest || state.fetchChoiceRequired) ConfirmDialog(
        title = uiText(R.string.ui_ward_data_review_dialogs_001), message = uiText(R.string.ui_ward_data_review_dialogs_002),
        confirmText = uiText(R.string.sync_replace_fetch),
        onConfirm = { dismissLatest(); viewModel.bringLatestData() }, onDismiss = dismissLatest)
    state.publicationReviewText?.let { text ->
        WardPublicationReviewDialog(text, viewModel::confirmPendingPublication, viewModel::dismissPublicationReview)
    }
}

@Composable
internal fun WardPublicationReviewDialog(
    text: String, onConfirm: () -> Unit, onDismiss: () -> Unit, simulation: Boolean = false
) {
    val uiText = rememberUiStrings()
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(uiText(R.string.sync_upload_data_only)) },
        text = { AppText(if (simulation) text else uiText(R.string.sync_upload_data_only_hint) + "\n\n" + text,
            Modifier.appDialogBody().verticalScroll(rememberScrollState())) },
        confirmButton = { AppButton(onClick = onConfirm) { AppText(uiText(R.string.sync_publish_confirm)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { AppText(uiText(R.string.ui_cancel)) } }
    )
}
