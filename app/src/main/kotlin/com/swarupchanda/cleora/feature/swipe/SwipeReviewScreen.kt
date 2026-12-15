package com.swarupchanda.cleora.feature.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.repository.SwipeRepository
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.SwipeFilter
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DangerButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.MediaTile
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.navigation.SwipeReviewRoute
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SwipeReviewUi(
    /** Items marked for deletion, most recently marked first. */
    val items: List<MediaItem>,
    val selected: Set<Long>,
    val selectedBytes: Long,
    val totalBytes: Long,
) {
    val allSelected: Boolean get() = selected.size == items.size
}

@HiltViewModel
class SwipeReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val swipe: SwipeRepository,
) : ViewModel() {
    private val sessionId = savedStateHandle.toRoute<SwipeReviewRoute>().sessionId

    /** Everything is selected by default, so the selection is stored as the items left out. */
    private val leftOut = MutableStateFlow<Set<Long>>(emptySet())

    val filter: StateFlow<SwipeFilter?> =
        swipe.session(sessionId).map { it?.filter }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val ui: StateFlow<SwipeReviewUi?> = combine(swipe.marked(sessionId), leftOut) { items, out ->
        val selected = HashSet<Long>(items.size)
        var selectedBytes = 0L
        var totalBytes = 0L
        for (item in items) {
            totalBytes += item.sizeBytes
            if (item.id !in out) {
                selected += item.id
                selectedBytes += item.sizeBytes
            }
        }
        SwipeReviewUi(items, selected, selectedBytes, totalBytes)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _keeping = MutableStateFlow(false)
    val keeping: StateFlow<Boolean> = _keeping.asStateFlow()

    private val _kept = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** Number of items just moved back to "keep". */
    val kept: SharedFlow<Int> = _kept.asSharedFlow()

    fun toggle(id: Long) = leftOut.update { if (id in it) it - id else it + id }

    fun selectAll() {
        leftOut.value = emptySet()
    }

    fun clearSelection() {
        leftOut.value = ui.value?.items?.mapTo(HashSet()) { it.id }.orEmpty()
    }

    fun selectedItems(): List<MediaItem> {
        val current = ui.value ?: return emptyList()
        return current.items.filter { it.id in current.selected }
    }

    /** Takes the selected items out of the deletion queue. */
    fun keepSelected() {
        val ids = ui.value?.selected?.toList().orEmpty()
        if (ids.isEmpty() || _keeping.value) return
        _keeping.value = true
        viewModelScope.launch {
            try {
                swipe.keep(sessionId, ids)
                _kept.tryEmit(ids.size)
            } finally {
                _keeping.value = false
            }
        }
    }

    /** Deleted items leave the list by themselves (the repository drops their decisions); forget their selection state. */
    fun onDeleted(ids: Collection<Long>) {
        if (ids.isNotEmpty()) leftOut.update { it - ids.toSet() }
    }
}

/** Everything marked for deletion in a session: deselect what to keep, then delete the rest after confirmation. */
@Composable
fun SwipeReviewScreen(
    sessionId: Long,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: SwipeReviewViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val keeping by viewModel.keeping.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(deletion) {
        deletion.completed.collect { outcome -> viewModel.onDeleted(outcome.removed.mapNotNull { it.mediaId }) }
    }
    LaunchedEffect(viewModel) {
        viewModel.kept.collect { count ->
            snackbar.showSnackbar(resources.getQuantityString(R.plurals.swipe_review_kept, count, formatCount(count)))
        }
    }

    val current = ui
    DetailScaffold(
        title = stringResource(R.string.swipe_review_title),
        subtitle = filter?.label(),
        onBack = onBack,
        actions = {
            if (current != null && current.items.isNotEmpty()) {
                if (current.allSelected) {
                    CleoraIconButton(R.drawable.ic_deselect, stringResource(R.string.action_clear), viewModel::clearSelection)
                } else {
                    CleoraIconButton(R.drawable.ic_select_all, stringResource(R.string.action_select_all), viewModel::selectAll)
                }
            }
        },
        bottomBar = {
            if (current != null && current.items.isNotEmpty()) {
                ReviewActionBar(
                    ui = current,
                    keeping = keeping,
                    onKeep = viewModel::keepSelected,
                    onDelete = { deletion.request(viewModel.selectedItems().map { it.toDeleteTarget() }, source = "swipeclean") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            when {
                current == null -> LoadingState(
                    stringResource(R.string.swipe_loading),
                    Modifier.padding(padding),
                )
                current.items.isEmpty() -> EmptyState(
                    icon = R.drawable.ic_task_alt,
                    title = stringResource(R.string.swipe_review_empty_title),
                    message = stringResource(R.string.swipe_review_empty_body),
                    actionLabel = stringResource(R.string.action_back),
                    onAction = onBack,
                    modifier = Modifier.padding(padding),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(108.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.screen,
                        end = Spacing.screen,
                        top = padding.calculateTopPadding() + Spacing.sm,
                        bottom = padding.calculateBottomPadding() + Spacing.lg,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                        ReviewHeader(current, videos = filter?.isVideo == true)
                    }
                    items(current.items, key = { it.id }) { item ->
                        MediaTile(
                            item = item,
                            selected = item.id in current.selected,
                            onToggle = { viewModel.toggle(item.id) },
                            onOpen = { onOpenMedia(item.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = padding.calculateBottomPadding()),
            )
        }
    }
    DeletionHost(deletion)
}

@Composable
private fun ReviewHeader(ui: SwipeReviewUi, videos: Boolean) {
    val count = ui.items.size
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatCount(count), style = MaterialTheme.typography.displaySmall.tabular())
            Spacer(Modifier.width(Spacing.sm))
            Text(
                pluralStringResource(if (videos) R.plurals.swipe_review_caption_videos else R.plurals.swipe_review_caption_photos, count),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Text(
            stringResource(R.string.swipe_review_recoverable, formatBytes(ui.totalBytes)),
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = CleoraThemeColors.current.delete,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.swipe_review_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Selection summary, "Keep selected" and the main "Delete selected" action. */
@Composable
private fun ReviewActionBar(
    ui: SwipeReviewUi,
    keeping: Boolean,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
) {
    val count = ui.selected.size
    CleoraCard(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            .fillMaxWidth(),
        padding = PaddingValues(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pluralStringResource(R.plurals.selected_count, count, formatCount(count)), style = MaterialTheme.typography.titleSmall)
                Text(
                    formatBytes(ui.selectedBytes),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            TonalButton(
                text = stringResource(R.string.swipe_review_keep_selected),
                onClick = onKeep,
                icon = R.drawable.ic_favorite,
                enabled = count > 0 && !keeping,
            )
        }
        Spacer(Modifier.height(Spacing.md))
        DangerButton(
            text = stringResource(R.string.swipe_review_delete_selected),
            onClick = onDelete,
            enabled = count > 0 && !keeping,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
