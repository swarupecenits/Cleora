package com.swarupchanda.cleora.feature.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.MediaThumbnail
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatDateTime
import com.swarupchanda.cleora.ui.components.formatDuration
import com.swarupchanda.cleora.ui.components.formatResolution
import com.swarupchanda.cleora.ui.components.openExternally
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.navigation.ViewerRoute
import com.swarupchanda.cleora.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface ViewerState {
    data object Loading : ViewerState
    data object Missing : ViewerState
    data class Ready(val item: MediaItem) : ViewerState
}

@HiltViewModel
class MediaViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    media: MediaRepository,
) : ViewModel() {
    private val mediaId = savedStateHandle.toRoute<ViewerRoute>().mediaId

    val state: StateFlow<ViewerState> = media.observe(mediaId)
        .map { item -> if (item == null) ViewerState.Missing else ViewerState.Ready(item) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewerState.Loading)
}

/** Full-screen preview with zoom, details, "open with" and delete. */
@Composable
fun MediaViewerScreen(
    mediaId: Long,
    onBack: () -> Unit,
    viewModel: MediaViewerViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var chrome by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(deletion) {
        deletion.completed.collect { outcome -> if (outcome.removed.any { it.mediaId == mediaId }) onBack() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (val s = state) {
            ViewerState.Loading -> Unit
            ViewerState.Missing -> EmptyState(
                icon = R.drawable.ic_image,
                title = stringResource(R.string.viewer_missing_title),
                message = stringResource(R.string.viewer_missing_body),
                modifier = Modifier.align(Alignment.Center),
            )
            is ViewerState.Ready -> {
                val item = s.item
                if (item.kind == MediaKind.IMAGE) {
                    ZoomableImage(item, onTap = { chrome = !chrome })
                } else {
                    MediaThumbnail(item, Modifier.fillMaxSize().clickable { chrome = !chrome }, sizePx = 1024)
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .clickable { context.openExternally(item.uri, item.mimeType) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_play_arrow),
                            contentDescription = stringResource(R.string.viewer_play),
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                if (chrome) {
                    ViewerTopBar(
                        item = item,
                        onBack = onBack,
                        onInfo = { showInfo = true },
                        onOpen = { context.openExternally(item.uri, item.mimeType) },
                        onDelete = { deletion.request(listOf(item.toDeleteTarget()), "viewer") },
                    )
                }
                if (showInfo) MediaInfoSheet(item, onDismiss = { showInfo = false })
            }
        }
        if (state !is ViewerState.Ready) {
            CleoraIconButton(
                R.drawable.ic_arrow_back,
                stringResource(R.string.action_back),
                onBack,
                tint = Color.White,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(Spacing.xs),
            )
        }
    }
    DeletionHost(deletion)
}

@Composable
private fun ZoomableImage(item: MediaItem, onTap: () -> Unit) {
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context).data(item.uri).size(2048).build(),
        contentDescription = item.displayName,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@Composable
private fun ViewerTopBar(item: MediaItem, onBack: () -> Unit, onInfo: () -> Unit, onOpen: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0x80000000))
            .statusBarsPadding()
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CleoraIconButton(R.drawable.ic_arrow_back, stringResource(R.string.action_back), onBack, tint = Color.White)
        Column(Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(formatBytes(item.sizeBytes), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
        CleoraIconButton(R.drawable.ic_info, stringResource(R.string.viewer_details), onInfo, tint = Color.White)
        CleoraIconButton(R.drawable.ic_open_in_new, stringResource(R.string.action_open_with), onOpen, tint = Color.White)
        CleoraIconButton(R.drawable.ic_delete, stringResource(R.string.action_delete), onDelete, tint = Color.White)
    }
}

@Composable
fun MediaInfoSheet(item: MediaItem, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.xxl)
                .padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(item.displayName, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            InfoLine(R.string.info_size, formatBytes(item.sizeBytes))
            formatResolution(item.width, item.height).takeIf { it.isNotEmpty() }?.let { InfoLine(R.string.info_resolution, it) }
            if (item.kind != MediaKind.IMAGE && item.durationMillis > 0) InfoLine(R.string.info_duration, formatDuration(item.durationMillis))
            InfoLine(R.string.info_captured, formatDateTime(item.captureTimeMillis))
            InfoLine(R.string.info_folder, item.folder.ifEmpty { "/" })
            item.mimeType?.let { InfoLine(R.string.info_type, it) }
            Spacer(Modifier.height(Spacing.sm))
        }
    }
}

@Composable
private fun InfoLine(label: Int, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
