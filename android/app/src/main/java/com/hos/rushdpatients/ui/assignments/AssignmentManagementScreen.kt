package com.hos.rushdpatients.ui.assignments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.ui.components.AppAlertDialog
import com.hos.rushdpatients.ui.components.AppCard
import com.hos.rushdpatients.ui.components.AppChoiceRow
import com.hos.rushdpatients.ui.components.AppDialogConfirmAction
import com.hos.rushdpatients.ui.components.AppDialogDismissAction
import com.hos.rushdpatients.ui.components.AppDialogHeader
import com.hos.rushdpatients.ui.components.AppIconButton
import com.hos.rushdpatients.ui.components.AppIcons
import com.hos.rushdpatients.ui.components.AppLoadingSize
import com.hos.rushdpatients.ui.components.AppLoadingState
import com.hos.rushdpatients.ui.components.AppNotice
import com.hos.rushdpatients.ui.components.AppOutlinedButton
import com.hos.rushdpatients.ui.components.AppText
import com.hos.rushdpatients.ui.components.AppTopBar
import com.hos.rushdpatients.ui.components.ConfirmDialog
import com.hos.rushdpatients.ui.components.LoadingButton
import com.hos.rushdpatients.ui.components.NoticeKind
import com.hos.rushdpatients.ui.components.readingPaneWidth
import com.hos.rushdpatients.ui.components.rememberUiStrings
import com.hos.rushdpatients.ui.components.scrollWhileDragging
import com.hos.rushdpatients.ui.components.verticalEdgeScrollFraction
import com.hos.rushdpatients.ui.components.verticalListDrag
import com.hos.rushdpatients.ui.doctors.DoctorRegistryReviewDialog
import com.hos.rushdpatients.ui.theme.UiBorder
import com.hos.rushdpatients.ui.theme.UiShape
import com.hos.rushdpatients.ui.theme.UiSpacing
import com.hos.rushdpatients.ui.ward.WardPublicationReviewDialog
import kotlin.math.roundToInt

internal typealias SaveAssignments = (List<Doctor>, Map<String, String?>) -> Unit

@Composable
internal fun AssignmentManagementScreen(
    onBack: () -> Unit,
    onOpenExport: (() -> Unit)? = null,
    viewModel: AssignmentManagementViewModel = hiltViewModel()
) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val pendingPublication by viewModel.hasPendingPublication.collectAsStateWithLifecycle()
    AssignmentWorkspace(viewModel.kind, data, viewModel.draft, viewModel.publication, pendingPublication,
        onBack = onBack, onSave = viewModel::save, onReviewPublication = viewModel::reviewPublication,
        onOpenExport = onOpenExport)
}

private data class AssignmentGroup(val id: String?, val label: String)
private data class TeamReview(val doctors: List<Doctor>, val moves: Map<String, String?>, val lines: List<String>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssignmentWorkspace(
    kind: AssignmentKind,
    data: AssignmentPageData?,
    draft: AssignmentDraft,
    publication: AssignmentPublication,
    hasPendingPublication: Boolean,
    onBack: () -> Unit,
    onSave: SaveAssignments,
    onReviewPublication: () -> Unit,
    onOpenExport: (() -> Unit)? = null,
    simulation: Boolean = false
) {
    val text = rememberUiStrings()
    var discard by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf<AssignmentMember?>(null) }
    var review by remember { mutableStateOf<TeamReview?>(null) }
    val drag = remember { AssignmentDrag() }
    val dragging by remember(drag) { derivedStateOf { drag.active != null } }
    val busy = draft.saving || publication.busy
    val back: () -> Unit = {
        if (!busy) {
            when {
                drag.active != null -> drag.end(cancelled = true)
                draft.moves.isEmpty() -> onBack()
                else -> discard = true
            }
        }
    }
    BackHandler(onBack = back)
    val unassigned = text(kind.unassigned)
    val groups = remember(data, unassigned) {
        data?.supervisors?.map { AssignmentGroup(it.id, it.fullName) }.orEmpty() + AssignmentGroup(null, unassigned)
    }
    val moves = draft.moves
    fun selectedSupervisor(member: AssignmentMember) =
        if (member.id in moves) moves[member.id] else member.supervisorId
    val membersByGroup = remember(data, groups, moves) {
        val groupIds = groups.mapTo(mutableSetOf(), AssignmentGroup::id)
        data?.members.orEmpty().sortedBy(AssignmentMember::name)
            .groupBy { selectedSupervisor(it).takeIf(groupIds::contains) }
    }
    fun supervisorName(id: String?) = groups.firstOrNull { it.id == id }?.label ?: unassigned
    fun save() {
        val page = data ?: return
        val moves = draft.moves
        if (kind == AssignmentKind.PATIENTS) {
            onSave(page.doctors, moves)
        } else {
            val members = page.members.associateBy(AssignmentMember::id)
            review = TeamReview(page.doctors, moves, moves.map { (id, target) ->
                val member = members[id]
                text(R.string.assignment_review_move, member?.name ?: text(R.string.assignment_missing_resident),
                    supervisorName(member?.supervisorId), supervisorName(target))
            })
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(text(kind.title), onBack = back, backEnabled = !busy) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).readingPaneWidth().padding(UiSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
            draft.issue?.let { AppNotice(it, kind = NoticeKind.ERROR) }
            if (data == null) {
                if (draft.issue == null) AppLoadingState(text(R.string.assignment_loading))
            } else {
                val publicationProgress = publication.progress
                val publicationIssue = publication.issue
                val publicationResult = publication.result
                if (publicationProgress != null) {
                    AppLoadingState(text(publicationProgress), size = AppLoadingSize.INLINE)
                } else if (publicationResult == R.string.sync_publication_bookkeeping_warning) {
                    AppNotice(text(publicationResult), kind = NoticeKind.WARNING, compact = true)
                } else if (hasPendingPublication || publicationIssue != null) {
                    val notice = listOfNotNull(
                        text(R.string.assignment_pending_publication).takeIf { hasPendingPublication }, publicationIssue
                    ).joinToString("\n")
                    AppNotice(notice, kind = NoticeKind.WARNING, compact = true,
                        actionLabel = text(R.string.assignment_review_publication), onAction = onReviewPublication,
                        actionEnabled = moves.isEmpty() && !busy && !dragging)
                } else if (publicationResult != null) {
                    AppNotice(text(publicationResult), kind = NoticeKind.SUCCESS, compact = true)
                }
                AssignmentGroups(
                    modifier = Modifier.weight(1f),
                    groups = groups,
                    members = membersByGroup,
                    drag = drag,
                    enabled = !busy,
                    onSelect = { selecting = it },
                    onDrop = draft::move
                )
                if (onOpenExport != null && moves.isEmpty() && !draft.saving) {
                    AppOutlinedButton(onClick = onOpenExport, enabled = !dragging && !busy,
                        modifier = Modifier.fillMaxWidth()) {
                        AppText(text(kind.exportTitle))
                    }
                } else {
                    LoadingButton(text = text(R.string.ui_save), loading = draft.saving,
                        enabled = moves.isNotEmpty() && !dragging && !busy,
                        modifier = Modifier.fillMaxWidth(), onClick = ::save)
                }
            }
        }
    }
    selecting?.let { member ->
        AppAlertDialog(
            onDismissRequest = { selecting = null },
            title = { AppDialogHeader(member.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    groups.forEach { group ->
                        AppChoiceRow(group.label, selectedSupervisor(member) == group.id, onClick = {
                            data?.members?.firstOrNull { it.id == member.id }?.let { draft.move(it, group.id) }
                            selecting = null
                        })
                    }
                }
            },
            confirmButton = { AppDialogDismissAction(onClick = { selecting = null }) }
        )
    }
    review?.let { reviewed ->
        AppAlertDialog(
            onDismissRequest = { review = null },
            title = { AppDialogHeader(text(R.string.ui_team_management_dialog_007)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
                    reviewed.lines.forEach { AppText(it) }
                }
            },
            confirmButton = {
                AppDialogConfirmAction(text = text(R.string.ui_save), onClick = {
                    review = null
                    onSave(reviewed.doctors, reviewed.moves)
                })
            },
            dismissButton = { AppDialogDismissAction(onClick = { review = null }) }
        )
    }
    if (discard) {
        ConfirmDialog(
            title = text(R.string.assignment_discard_title),
            message = text(R.string.assignment_discard_message),
            destructive = true,
            onConfirm = { draft.clear(); discard = false; onBack() },
            onDismiss = { discard = false }
        )
    }
    when (val reviewed = publication.review) {
        is AssignmentPublicationReview.Ward -> WardPublicationReviewDialog(
            reviewed.text, publication::confirm, publication::dismissReview, simulation = simulation)
        is AssignmentPublicationReview.Registry -> DoctorRegistryReviewDialog(
            action = "publish", registryReview = reviewed.doctors, pendingSummary = reviewed.summary,
            reviewCurrent = data?.doctors == reviewed.doctors, busy = publication.busy,
            onConfirm = publication::confirm, onDismiss = publication::dismissReview, simulation = simulation)
        null -> Unit
    }
}

@Composable
private fun AssignmentGroups(
    modifier: Modifier,
    groups: List<AssignmentGroup>,
    members: Map<String?, List<AssignmentMember>>,
    drag: AssignmentDrag,
    enabled: Boolean,
    onSelect: (AssignmentMember) -> Unit,
    onDrop: (AssignmentMember, String?) -> Unit
) {
    val text = rememberUiStrings()
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val edge = with(LocalDensity.current) { UiSpacing.touchTarget.toPx() }
    val draggedMember by remember(drag) { derivedStateOf { drag.active?.member } }
    val dragging = draggedMember != null
    val drop by rememberUpdatedState(onDrop)
    DisposableEffect(drag) {
        onDispose { drag.end(cancelled = true) }
    }
    LaunchedEffect(drag, dragging, enabled, edge) {
        if (!enabled) drag.end(cancelled = true)
        else if (dragging) scroll.scrollWhileDragging(
            edge, { drag.active != null }, { drag.edgeFraction(edge) }, drag::updateTarget
        )
    }
    Box(modifier.fillMaxWidth().clipToBounds().onGloballyPositioned { drag.viewport = it }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(UiSpacing.small)) {
            groups.forEach { group ->
                key(group.id) {
                    DisposableEffect(group.id) {
                        onDispose { drag.groups.remove(group.id) }
                    }
                    val highlighted = drag.target?.let { it.id == group.id } == true
                    AppCard(
                        modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                            drag.groups[group.id] = group to it
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (highlighted) colors.primaryContainer else colors.surface,
                            contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface
                        ),
                        border = if (highlighted) UiBorder.stroke(selected = true)
                            else BorderStroke(UiBorder.normalWidth, colors.outline)
                    ) {
                        Column(Modifier.padding(UiSpacing.small)) {
                            AppText(group.label, Modifier.padding(UiSpacing.small), style = MaterialTheme.typography.titleMedium)
                            val rows = members[group.id].orEmpty()
                            if (rows.isEmpty()) {
                                AppText(text(R.string.assignment_empty_group), Modifier.padding(UiSpacing.small),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            rows.forEach { member ->
                                key(member.id) {
                                    val latestMember by rememberUpdatedState(member)
                                    var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                    var handle by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = UiSpacing.touchTarget)
                                            .onGloballyPositioned { row = it }
                                            .alpha(if (draggedMember?.id == member.id) 0.4f else 1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppText(member.name, Modifier.weight(1f)
                                            .heightIn(min = UiSpacing.touchTarget)
                                            .clickable(enabled = enabled && !dragging, role = Role.Button) { onSelect(member) }
                                            .padding(UiSpacing.small))
                                        AppIconButton(
                                            label = text(R.string.assignment_move_member, member.name),
                                            icon = AppIcons.DragHandle,
                                            enabled = enabled,
                                            onClick = { if (!dragging) onSelect(member) },
                                            modifier = Modifier.onGloballyPositioned { handle = it }
                                                .verticalListDrag(
                                                    key = member.id,
                                                    enabled = enabled,
                                                    onStart = { drag.start(latestMember, row, handle, it) },
                                                    onMove = { drag.move(member.id, it) },
                                                    onFinish = { cancelled ->
                                                        if (drag.active?.member?.id == member.id) {
                                                            val target = drag.end(cancelled)
                                                            if (target != null) drop(latestMember, target.id)
                                                        }
                                                    }
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        draggedMember?.let { member ->
            Surface(
                Modifier.fillMaxWidth().offset { IntOffset(0, drag.active?.top?.roundToInt() ?: 0) },
                shape = UiShape.card,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                AppText(member.name, Modifier.padding(UiSpacing.medium))
            }
        }
    }
}

private data class ActiveAssignmentDrag(val member: AssignmentMember, val top: Float, val pointerY: Float)

private class AssignmentDrag {
    var viewport: LayoutCoordinates? = null
    val groups = mutableMapOf<String?, Pair<AssignmentGroup, LayoutCoordinates>>()
    var active by mutableStateOf<ActiveAssignmentDrag?>(null)
        private set
    var target by mutableStateOf<AssignmentGroup?>(null)
        private set

    fun start(member: AssignmentMember, row: LayoutCoordinates?, handle: LayoutCoordinates?, touch: Offset) {
        val view = viewport?.takeIf { it.isAttached } ?: return
        if (active != null || row?.isAttached != true || handle?.isAttached != true) return
        active = ActiveAssignmentDrag(member, view.localPositionOf(row, Offset.Zero).y,
            view.localPositionOf(handle, touch).y)
        updateTarget()
    }

    fun move(id: String, pixels: Float) {
        val current = active?.takeIf { it.member.id == id } ?: return
        active = current.copy(top = current.top + pixels, pointerY = current.pointerY + pixels)
        updateTarget()
    }

    fun end(cancelled: Boolean): AssignmentGroup? {
        updateTarget()
        val destination = target.takeUnless { cancelled }
        active = null
        target = null
        return destination
    }

    fun edgeFraction(edge: Float): Float {
        val view = viewport?.takeIf { it.isAttached } ?: return 0f
        val pointer = active?.pointerY ?: return 0f
        return verticalEdgeScrollFraction(pointer, view.size.height.toFloat(), edge)
    }

    fun updateTarget() {
        val view = viewport?.takeIf { it.isAttached }
        val pointer = active?.pointerY
        target = if (view == null || pointer == null || pointer !in 0f..view.size.height.toFloat()) null else
            groups.values.firstOrNull { (_, bounds) ->
                bounds.isAttached && view.localBoundingBoxOf(bounds, clipBounds = false).let {
                    pointer >= it.top && pointer < it.bottom
                }
            }?.first
    }
}
