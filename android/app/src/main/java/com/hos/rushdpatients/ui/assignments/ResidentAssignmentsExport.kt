package com.hos.rushdpatients.ui.assignments

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hos.rushdpatients.R
import com.hos.rushdpatients.config.ProjectConfigStore
import com.hos.rushdpatients.data.repository.DisplayPreferencesStore
import com.hos.rushdpatients.data.repository.DoctorRepository
import com.hos.rushdpatients.domain.auth.AdminAuthorizer
import com.hos.rushdpatients.domain.auth.SessionManager
import com.hos.rushdpatients.domain.doctor.DoctorTeams
import com.hos.rushdpatients.domain.doctor.ResidentRosterGroup
import com.hos.rushdpatients.domain.report.ReportFileNames
import com.hos.rushdpatients.pdf.ClinicalPdfCache
import com.hos.rushdpatients.pdf.MediaStoreSaver
import com.hos.rushdpatients.pdf.PdfAssignmentRenderer
import com.hos.rushdpatients.pdf.PdfExportOptions
import com.hos.rushdpatients.ui.components.UiStrings
import com.hos.rushdpatients.ui.report.AssignmentExportContent
import com.hos.rushdpatients.ui.report.AssignmentExportUiState
import com.hos.rushdpatients.ui.theme.AppThemePreset
import com.hos.rushdpatients.util.ShiftDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ResidentRosterSnapshot(
    val groups: List<ResidentRosterGroup>, val accent: AppThemePreset, val isCurrent: suspend () -> Boolean
)

/** Local preview and exact-file Save. The snapshot contains only the names shown in the PDF. */
internal class ResidentAssignmentsExport(
    private val context: Context,
    private val text: UiStrings,
    private val scope: CoroutineScope,
    private val renderer: PdfAssignmentRenderer,
    private val saver: MediaStoreSaver,
    val simulation: Boolean = false,
    private val capture: suspend () -> ResidentRosterSnapshot
) {
    private class Preview(
        val source: ResidentRosterSnapshot, val file: File, val digest: String, val name: String, val uri: Uri
    )

    private val _state = MutableStateFlow(AssignmentExportUiState())
    val state = _state.asStateFlow()
    private var prepared: Preview? = null
    private var operation: Job? = null
    private var generation = 0L

    fun preview() {
        if (_state.value.busy || _state.value.previewUri != null) return
        discardPreview()
        run(R.string.ui_report_local_actions_002) {
            var temporary: File? = null
            try {
                val next = withContext(Dispatchers.IO) {
                    val snapshot = capture()
                    require(snapshot.groups.isNotEmpty()) { text(R.string.resident_assignments_export_empty) }
                    val reportDate = ShiftDate.current()
                    val name = ReportFileNames.pdf(reportDate, route = "resident-assignments", demo = simulation)
                    val dir = File(context.cacheDir, "pdf_previews").apply { mkdirs() }
                    val file = File.createTempFile("resident_assignments_", ".pdf", dir)
                    temporary = file
                    renderer.exportResidentRoster(snapshot.groups, PdfExportOptions(appTheme = snapshot.accent), file,
                        documentLabel = text(R.string.demo_document_label).takeIf { simulation },
                        reportDate = reportDate)
                    check(snapshot.isCurrent()) { text(R.string.ui_report_pdf_workspace_003) }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, name)
                    Preview(snapshot, file, ClinicalPdfCache.digest(file), name, uri)
                }
                prepared = next
                temporary = null
                _state.update { it.copy(previewUri = next.uri) }
            } finally {
                temporary?.let { ClinicalPdfCache.delete(listOf(it)) }
            }
        }
    }

    fun previewOpened(uri: Uri) {
        if (prepared?.uri == uri && _state.value.previewUri == uri) {
            _state.update { it.copy(previewUri = null, reviewed = true) }
        }
    }

    fun viewerUnavailable() {
        discardPreview()
        _state.update { it.copy(error = text(R.string.ui_report_local_actions_012)) }
    }

    fun save() {
        val preview = prepared ?: return
        if (_state.value.busy || !_state.value.reviewed) return
        run(R.string.ui_report_local_actions_011) {
            try {
                withContext(Dispatchers.IO) {
                    check(preview.file.isFile && ClinicalPdfCache.digest(preview.file) == preview.digest &&
                        preview.source.isCurrent()) { text(R.string.ui_report_pdf_workspace_003) }
                    checkNotNull(saver.savePdf(context, preview.file, preview.name, verifyContents = true)) {
                        text(R.string.ui_report_local_actions_011)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                discardPreview()
                throw error
            }
            _state.update { it.copy(savedMessage = text(R.string.resident_assignments_export_saved)) }
        }
    }

    fun dismissMessage() = _state.update { it.copy(savedMessage = null) }

    fun clear() {
        generation++
        operation?.cancel()
        operation = null
        discardPreview()
        _state.value = AssignmentExportUiState()
    }

    private fun discardPreview() {
        prepared?.file?.let { ClinicalPdfCache.delete(listOf(it)) }
        prepared = null
        _state.update { it.copy(previewUri = null, reviewed = false) }
    }

    private fun run(failure: Int, block: suspend () -> Unit) {
        val request = ++generation
        _state.update { it.copy(busy = true, loading = true, error = null, savedMessage = null) }
        operation = scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation == request) _state.update { it.copy(error = error.message ?: text(failure)) }
            } finally {
                if (generation == request) _state.update { it.copy(busy = false, loading = false) }
            }
        }
    }
}

@HiltViewModel
internal class ResidentAssignmentsExportViewModel @Inject constructor(
    @ApplicationContext context: Context,
    text: UiStrings,
    renderer: PdfAssignmentRenderer,
    saver: MediaStoreSaver,
    doctors: DoctorRepository,
    authorizer: AdminAuthorizer,
    projects: ProjectConfigStore,
    sessions: SessionManager,
    display: DisplayPreferencesStore
) : ViewModel() {
    internal val export = ResidentAssignmentsExport(context, text, viewModelScope, renderer, saver) {
        val project = projects.current()
        val session = sessions.current()
        val actorId = authorizer.requireAdmin().id
        val groups = DoctorTeams.residentRoster(doctors.getAll())
        val accent = display.get().preset
        ResidentRosterSnapshot(groups, accent) {
            DoctorTeams.residentRoster(doctors.getAll()) == groups && display.get().preset == accent &&
                authorizer.requireAdmin().id == actorId && sessions.current() == session && projects.current() == project
        }
    }

    override fun onCleared() = export.clear()
}

@Composable
internal fun ResidentAssignmentsExportScreen(onBack: () -> Unit, viewModel: ResidentAssignmentsExportViewModel = hiltViewModel()) {
    ResidentAssignmentsExportWorkspace(onBack, viewModel.export)
}

@Composable
internal fun ResidentAssignmentsExportWorkspace(onBack: () -> Unit, export: ResidentAssignmentsExport) {
    val state by export.state.collectAsStateWithLifecycle()
    AssignmentExportContent(AssignmentKind.RESIDENTS, state, export.simulation, onBack,
        onPreview = export::preview, onSave = export::save, onPreviewOpened = export::previewOpened,
        onViewerUnavailable = export::viewerUnavailable, onDismissMessage = export::dismissMessage)
}
