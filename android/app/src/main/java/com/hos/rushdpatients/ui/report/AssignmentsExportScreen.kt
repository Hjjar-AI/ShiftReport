package com.hos.rushdpatients.ui.report

import com.hos.rushdpatients.ui.components.readingPaneWidth
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.assignments.AssignmentKind
import com.hos.rushdpatients.ui.components.*
import com.hos.rushdpatients.ui.theme.UiSpacing

/** Local, names-only admin export; deliberately separate from clinical report delivery. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignmentsExportScreen(onBack: () -> Unit, viewModel: ReportPreviewViewModel = hiltViewModel()) {
    AssignmentsExportWorkspace(onBack, remember(viewModel) { LiveReportController(viewModel) })
}

/** Both real and demo sessions use this UI; only their data/actions differ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssignmentsExportWorkspace(onBack: () -> Unit, controller: ReportController) {
    val state by controller.state.collectAsStateWithLifecycle()
    val reviewed = state.pdfReviewUris["assignments"]?.let { it in state.openedPdfUris } == true
    AssignmentExportContent(AssignmentKind.PATIENTS, AssignmentExportUiState(
        busy = state.isBusy,
        loading = state.loading || state.previewingPdf || state.exportingLocalPdf,
        canExport = state.isAdmin && state.shift != null,
        previewUri = state.pdfPreviewUri, reviewed = reviewed, error = state.error, savedMessage = state.snackbar
    ), simulation = controller.simulation, onBack = onBack,
        onPreview = { controller.previewExportPdf("assignments", draft = false) }, onSave = controller::exportAssignments,
        onPreviewOpened = controller::onPdfPreviewOpened, onViewerUnavailable = controller::onPdfViewerUnavailable,
        onDismissMessage = controller::dismissSnackbar, onReload = { controller.load() })
}

internal data class AssignmentExportUiState(
    val busy: Boolean = false,
    val loading: Boolean = false,
    val canExport: Boolean = true,
    val previewUri: Uri? = null,
    val reviewed: Boolean = false,
    val error: String? = null,
    val savedMessage: String? = null
)

@Composable
internal fun AssignmentExportContent(
    kind: AssignmentKind, state: AssignmentExportUiState, simulation: Boolean, onBack: () -> Unit,
    onPreview: () -> Unit, onSave: () -> Unit, onPreviewOpened: (Uri) -> Unit, onViewerUnavailable: () -> Unit,
    onDismissMessage: () -> Unit, onReload: (() -> Unit)? = null
) {
    val text = rememberUiStrings()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    BackHandler { if (!state.busy) onBack() }
    LaunchedEffect(state.previewUri) {
        val uri = state.previewUri ?: return@LaunchedEffect
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            onPreviewOpened(uri)
        } catch (_: Exception) {
            onViewerUnavailable()
        }
    }
    AppSnackbarEffect(state.savedMessage, snackbar, onDismissMessage)
    Scaffold(
        topBar = { AppTopBar(title = text(kind.exportTitle), onBack = { if (!state.busy) onBack() }) },
        snackbarHost = { AppSnackbarHost(snackbar, singleLine = true) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).readingPaneWidth().verticalScroll(rememberScrollState()).padding(UiSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(UiSpacing.section)) {
            if (simulation) AppNotice(text(R.string.demo_simulation_notice))
            AppText(text(kind.exportHelp))
            LoadingButton(
                text = text(if (state.reviewed) R.string.ui_save else kind.exportPreview),
                loading = state.loading,
                enabled = !state.busy && state.canExport,
                modifier = Modifier.fillMaxWidth(),
                onClick = if (state.reviewed) onSave else onPreview)
            state.error?.let {
                AppNotice(it, kind = NoticeKind.ERROR)
                if (onReload != null) AppTextButton(onClick = onReload, enabled = !state.busy) {
                    AppText(text(R.string.ui_recovery_reload_report))
                }
            }
        }
    }
}
