package com.swarupchanda.cleora.ui.delete

import android.app.Activity
import android.content.IntentSender
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.delete.ConsentRequest
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.DeletionOutcome
import com.swarupchanda.cleora.data.delete.DeletionRepository
import com.swarupchanda.cleora.data.delete.FailedTarget
import com.swarupchanda.cleora.data.delete.FailureReason
import com.swarupchanda.cleora.data.delete.TargetKind
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.domain.model.DeleteMode
import com.swarupchanda.cleora.ui.components.DangerButton
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DeletionState {
    data object Idle : DeletionState

    /** Our own confirmation, shown before anything happens. */
    data class Confirm(
        val targets: List<DeleteTarget>,
        val bytes: Long,
        val mode: DeleteMode,
        /** Files outside MediaStore; these are always deleted permanently. */
        val permanentFiles: Int,
    ) : DeletionState

    /** Waiting for the system confirmation dialog. */
    data class AwaitingApproval(val id: Int, val intentSender: IntentSender, val count: Int) : DeletionState

    data object Working : DeletionState

    data class Done(val outcome: DeletionOutcome) : DeletionState
}

/**
 * Drives one deletion: confirm -> system approval(s) -> delete files -> verify -> report.
 * Each screen gets its own instance; screens observe [completed] to clear their selection.
 */
@HiltViewModel
class DeletionViewModel @Inject constructor(
    private val repository: DeletionRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<DeletionState>(DeletionState.Idle)
    val state: StateFlow<DeletionState> = _state.asStateFlow()

    private val _completed = MutableSharedFlow<DeletionOutcome>(extraBufferCapacity = 1)
    val completed: SharedFlow<DeletionOutcome> = _completed.asSharedFlow()

    private var source = ""
    private var mode = DeleteMode.TRASH
    private val consentQueue = ArrayDeque<ConsentRequest>()
    private var legacyMode = false
    private var pendingFiles: List<DeleteTarget> = emptyList()
    private val removed = ArrayList<DeleteTarget>()
    private val failed = ArrayList<FailedTarget>()
    private var approvalId = 0
    private var launchedId = -1

    /** Shows the confirmation for [targets]. [source] labels the cleanup in history. */
    fun request(targets: List<DeleteTarget>, source: String) {
        if (targets.isEmpty() || _state.value !is DeletionState.Idle && _state.value !is DeletionState.Done) return
        this.source = source
        viewModelScope.launch {
            val chosen = settings.current().deleteMode
            mode = if (repository.supportsTrash) chosen else DeleteMode.PERMANENT
            val unique = targets.distinctBy { it.key }
            _state.value = DeletionState.Confirm(
                targets = unique,
                bytes = unique.sumOf { it.sizeBytes },
                mode = mode,
                permanentFiles = unique.count { it.kind != TargetKind.MEDIA },
            )
        }
    }

    fun cancel() {
        if (_state.value is DeletionState.Confirm) _state.value = DeletionState.Idle
    }

    fun confirm() {
        val confirm = _state.value as? DeletionState.Confirm ?: return
        _state.value = DeletionState.Working
        removed.clear()
        failed.clear()
        consentQueue.clear()
        val (media, files) = confirm.targets.partition { it.kind == TargetKind.MEDIA }
        pendingFiles = files
        viewModelScope.launch {
            if (media.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    legacyMode = false
                    consentQueue.addAll(repository.consentRequests(media, mode))
                } else {
                    legacyMode = true
                    val legacy = repository.deleteLegacyMedia(media)
                    removed += legacy.removed
                    failed += legacy.failed
                    consentQueue.addAll(legacy.needsConsent)
                }
            }
            nextStep()
        }
    }

    /** Called by the UI right before launching the system dialog, so it is launched only once. */
    fun markLaunched(id: Int): Boolean {
        if (launchedId == id) return false
        launchedId = id
        return true
    }

    fun onApprovalResult(granted: Boolean) {
        val request = consentQueue.removeFirstOrNull() ?: return
        _state.value = DeletionState.Working
        viewModelScope.launch {
            if (!granted) {
                failed += request.targets.map { FailedTarget(it, FailureReason.DECLINED) }
            } else if (legacyMode) {
                request.targets.forEach { t ->
                    if (repository.retryLegacy(t)) removed += t else failed += FailedTarget(t, FailureReason.FAILED)
                }
            } else {
                val (gone, still) = repository.verifyMedia(request.targets)
                removed += gone
                failed += still.map { FailedTarget(it, FailureReason.FAILED) }
            }
            nextStep()
        }
    }

    private suspend fun nextStep() {
        val next = consentQueue.firstOrNull()
        if (next != null) {
            _state.value = DeletionState.AwaitingApproval(++approvalId, next.intentSender, next.targets.size)
            return
        }
        if (pendingFiles.isNotEmpty()) {
            val (gone, notGone) = repository.deleteFiles(pendingFiles)
            removed += gone
            failed += notGone
            pendingFiles = emptyList()
        }
        val outcome = DeletionOutcome(
            removed = removed.toList(),
            failed = failed.toList(),
            trashed = mode == DeleteMode.TRASH && removed.any { it.kind == TargetKind.MEDIA },
        )
        repository.commit(outcome, source)
        _state.value = DeletionState.Done(outcome)
        _completed.tryEmit(outcome)
    }

    fun dismissResult() {
        if (_state.value is DeletionState.Done) _state.value = DeletionState.Idle
    }
}

/** Renders the deletion flow for [viewModel]: confirmation, system approval, progress and the result sheet. */
@Composable
fun DeletionHost(viewModel: DeletionViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onApprovalResult(result.resultCode == Activity.RESULT_OK)
    }

    when (val s = state) {
        is DeletionState.Confirm -> ConfirmDeleteDialog(s, onConfirm = viewModel::confirm, onDismiss = viewModel::cancel)
        is DeletionState.AwaitingApproval -> {
            LaunchedEffect(s.id) {
                if (viewModel.markLaunched(s.id)) {
                    launcher.launch(IntentSenderRequest.Builder(s.intentSender).build())
                }
            }
            WorkingDialog(stringResource(R.string.delete_waiting_for_approval))
        }
        DeletionState.Working -> WorkingDialog(stringResource(R.string.delete_working))
        is DeletionState.Done -> DeletionResultSheet(s.outcome, onDismiss = viewModel::dismissResult)
        DeletionState.Idle -> Unit
    }
}

@Composable
private fun ConfirmDeleteDialog(state: DeletionState.Confirm, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val count = state.targets.size
    // Trash only applies to MediaStore items; when none are selected, everything is deleted permanently.
    val trash = state.mode == DeleteMode.TRASH && state.permanentFiles < count
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            IconBadge(
                icon = if (trash) R.drawable.ic_auto_delete else R.drawable.ic_delete_forever,
                tint = CleoraThemeColors.current.danger,
                size = 52.dp,
                iconSize = 26.dp,
            )
        },
        title = {
            Text(
                pluralStringResource(
                    if (trash) R.plurals.delete_confirm_title_trash else R.plurals.delete_confirm_title_permanent,
                    count,
                    formatCount(count),
                ),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    stringResource(R.string.delete_confirm_size, formatBytes(state.bytes)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(if (trash) R.string.delete_confirm_body_trash else R.string.delete_confirm_body_permanent),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (trash && state.permanentFiles > 0) {
                    Text(
                        pluralStringResource(R.plurals.delete_confirm_files_permanent, state.permanentFiles, formatCount(state.permanentFiles)),
                        style = MaterialTheme.typography.bodySmall,
                        color = CleoraThemeColors.current.danger,
                    )
                }
            }
        },
        confirmButton = {
            DangerButton(
                text = stringResource(if (trash) R.string.action_move_to_trash else R.string.action_delete_permanently),
                onClick = onConfirm,
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun WorkingDialog(message: String) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(Spacing.lg))
                Text(message, style = MaterialTheme.typography.bodyLarge)
            }
        },
    )
}

@Composable
private fun DeletionResultSheet(outcome: DeletionOutcome, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val colors = CleoraThemeColors.current
    val declined = outcome.failed.count { it.reason == FailureReason.DECLINED }
    val problems = outcome.failed.filter { it.reason != FailureReason.DECLINED }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.xxl)
                .padding(bottom = Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val success = outcome.removed.isNotEmpty()
            IconBadge(
                icon = if (success) R.drawable.ic_task_alt else R.drawable.ic_info,
                tint = if (success) colors.success else MaterialTheme.colorScheme.primary,
                size = 64.dp,
                iconSize = 32.dp,
            )
            Spacer(Modifier.height(Spacing.lg))
            Text(
                text = when {
                    success && outcome.trashed -> pluralStringResource(R.plurals.delete_result_trashed, outcome.removed.size, formatCount(outcome.removed.size))
                    success -> pluralStringResource(R.plurals.delete_result_deleted, outcome.removed.size, formatCount(outcome.removed.size))
                    else -> stringResource(R.string.delete_result_nothing)
                },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (success) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    stringResource(
                        if (outcome.trashed) R.string.delete_result_trash_note else R.string.delete_result_freed,
                        formatBytes(outcome.bytesFreed),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (declined > 0) {
                Spacer(Modifier.height(Spacing.md))
                Text(
                    pluralStringResource(R.plurals.delete_result_declined, declined, formatCount(declined)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (problems.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    pluralStringResource(R.plurals.delete_result_failed, problems.size, formatCount(problems.size)),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.danger,
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((problems.size.coerceAtMost(5) * 28).dp),
                ) {
                    items(problems, key = { it.target.key }) { f ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = colors.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text(f.target.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xl))
            PrimaryButton(text = stringResource(R.string.action_done), onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}
