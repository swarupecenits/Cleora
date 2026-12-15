package com.swarupchanda.cleora.feature.clean.messaging

import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.DeletionOutcome
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.FilesRepository
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.data.repository.GrantPurpose
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.classify.MessagingPaths
import com.swarupchanda.cleora.domain.model.CleanupSafety
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.feature.clean.files.EXTERNAL_STORAGE_DOCUMENTS
import com.swarupchanda.cleora.feature.clean.files.succeeded
import com.swarupchanda.cleora.feature.clean.files.treePathOf
import com.swarupchanda.cleora.feature.clean.files.withoutMirrors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Messaging bucket as shown to the user; copies of sent media form their own group. */
enum class MessagingGroupKind {
    STATUSES, SENT, IMAGES, VIDEOS, GIFS, VOICE_NOTES, VIDEO_NOTES, AUDIO, DOCUMENTS, STICKERS, PROFILE_PHOTOS, OTHER;

    /** Photo-like groups open as a grid, the rest as a list. */
    val prefersGrid: Boolean
        get() = when (this) {
            VOICE_NOTES, AUDIO, DOCUMENTS, OTHER -> false
            else -> true
        }
}

internal fun MessagingInfo.groupKind(): MessagingGroupKind =
    if (isSent) {
        MessagingGroupKind.SENT
    } else {
        when (bucket) {
            MessagingBucket.STATUSES -> MessagingGroupKind.STATUSES
            MessagingBucket.IMAGES -> MessagingGroupKind.IMAGES
            MessagingBucket.VIDEOS -> MessagingGroupKind.VIDEOS
            MessagingBucket.GIFS -> MessagingGroupKind.GIFS
            MessagingBucket.VOICE_NOTES -> MessagingGroupKind.VOICE_NOTES
            MessagingBucket.VIDEO_NOTES -> MessagingGroupKind.VIDEO_NOTES
            MessagingBucket.AUDIO -> MessagingGroupKind.AUDIO
            MessagingBucket.DOCUMENTS -> MessagingGroupKind.DOCUMENTS
            MessagingBucket.STICKERS -> MessagingGroupKind.STICKERS
            MessagingBucket.PROFILE_PHOTOS -> MessagingGroupKind.PROFILE_PHOTOS
            MessagingBucket.OTHER -> MessagingGroupKind.OTHER
        }
    }

data class MessagingGroupKey(val app: MessagingApp, val kind: MessagingGroupKind) {
    fun encode(): String = "${app.name}|${kind.name}"

    companion object {
        fun decode(value: String?): MessagingGroupKey? {
            val parts = value?.split('|') ?: return null
            if (parts.size != 2) return null
            val app = MessagingApp.entries.firstOrNull { it.name == parts[0] } ?: return null
            val kind = MessagingGroupKind.entries.firstOrNull { it.name == parts[1] } ?: return null
            return MessagingGroupKey(app, kind)
        }
    }
}

data class MessagingGroup(
    val key: MessagingGroupKey,
    /** Largest first. */
    val items: List<FileItem>,
    val bytes: Long,
    /** SAFE only when every item is usually safe to delete (statuses, profile-photo caches). */
    val safety: CleanupSafety,
)

data class MessagingAppSection(val app: MessagingApp, val groups: List<MessagingGroup>, val count: Int, val bytes: Long)

data class MessagingOverview(
    val sections: List<MessagingAppSection>,
    val count: Int,
    val bytes: Long,
    val safeCount: Int,
    val safeBytes: Long,
)

private data class MessagingContent(
    val overview: MessagingOverview,
    val groups: Map<MessagingGroupKey, MessagingGroup>,
    /** Folders that hold known messaging files, to open the folder picker in the right place. */
    val locations: Set<String>,
)

/** A granted folder that matters for messaging, with the apps it covers. */
data class MessagingFolder(val grant: FolderGrant, val apps: Set<MessagingApp>)

data class MessagingAccessUi(
    val allFiles: Boolean = false,
    val folders: List<MessagingFolder> = emptyList(),
    /** Apps whose media folder (with its hidden sub-folders) CLEORA can read. */
    val coveredApps: Set<MessagingApp> = emptySet(),
    val noMedia: Boolean = false,
    val partialMedia: Boolean = false,
)

enum class MessagingNotice { ADDED, NOT_MESSAGING_FOLDER, FAILED, REMOVE_FAILED, PICKER_UNAVAILABLE }

enum class MessagingSort { LARGEST, NEWEST, OLDEST }

enum class DetailLayout { GRID, LIST }

data class MessagingDetail(
    val key: MessagingGroupKey,
    /** Null when the group no longer exists, e.g. after everything in it was deleted. */
    val group: MessagingGroup?,
    /** Items in display order. */
    val items: List<FileItem>,
    val sizes: Map<String, Long>,
)

data class MessagingUiState(
    /** Null until the first list arrives. */
    val overview: MessagingOverview? = null,
    val access: MessagingAccessUi = MessagingAccessUi(),
    val scanning: Boolean = false,
    /** False until a scan has completed at least once. */
    val scannedOnce: Boolean = true,
    val notice: MessagingNotice? = null,
    /** The bucket being browsed, or null on the overview. */
    val open: MessagingGroupKey? = null,
    val detail: MessagingDetail? = null,
    val sort: MessagingSort = MessagingSort.LARGEST,
    val layout: DetailLayout = DetailLayout.GRID,
    /** Selected keys inside the open bucket. */
    val selected: Set<String> = emptySet(),
    val selectedBytes: Long = 0L,
)

private data class Environment(
    val access: MessagingAccessUi,
    val scanning: Boolean,
    val scannedOnce: Boolean,
    val notice: MessagingNotice?,
)

private data class DetailUi(
    val detail: MessagingDetail?,
    val sort: MessagingSort,
    val layout: DetailLayout,
    val selected: Set<String>,
    val selectedBytes: Long,
)

/** Apps whose media folders can be granted through the system folder picker, in display order. */
internal val grantableApps: List<MessagingApp> = MessagingPaths.grantableRoots.map { it.app }.distinct()

/** Messaging apps whose media root lies inside (or is) the granted folder at [treePath]. */
internal fun appsCoveredBy(treePath: String): Set<MessagingApp> {
    if (treePath.isEmpty()) return grantableApps.toSet()
    MessagingPaths.detect("$treePath/")?.let { return setOf(it.app) }
    return MessagingPaths.grantableRoots
        .filter { it.relativePath.startsWith("$treePath/", ignoreCase = true) }
        .mapTo(LinkedHashSet()) { it.app }
}

@HiltViewModel
class MessagingViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val files: FilesRepository,
    private val access: AccessRepository,
    private val scanEngine: ScanEngine,
    settings: SettingsRepository,
) : ViewModel() {

    private val content: StateFlow<MessagingContent?> = files.messagingFiles()
        .map { buildContent(it.withoutMirrors()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val openKey: Flow<MessagingGroupKey?> = savedStateHandle.getStateFlow<String?>(KEY_OPEN, null)
        .map { MessagingGroupKey.decode(it) }
        .distinctUntilChanged()

    private val sort: Flow<MessagingSort> = savedStateHandle.getStateFlow(KEY_SORT, MessagingSort.LARGEST.name)
        .map { name -> MessagingSort.entries.firstOrNull { it.name == name } ?: MessagingSort.LARGEST }
        .distinctUntilChanged()

    private val layout: Flow<DetailLayout> = combine(openKey, savedStateHandle.getStateFlow(KEY_LAYOUT, "")) { key, name ->
        DetailLayout.entries.firstOrNull { it.name == name }
            ?: if (key?.kind?.prefersGrid == false) DetailLayout.LIST else DetailLayout.GRID
    }.distinctUntilChanged()

    private val detail: StateFlow<MessagingDetail?> = combine(content, openKey, sort) { c, key, s ->
        if (c == null || key == null) null else buildDetail(c, key, s)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val selection = MutableStateFlow<Set<String>>(emptySet())
    private val notice = MutableStateFlow<MessagingNotice?>(null)

    private val environment: Flow<Environment> = combine(
        access.state,
        files.grants,
        scanEngine.state,
        settings.lastScanAt,
        notice,
    ) { a, grants, scan, last, n ->
        Environment(accessUi(a, grants), scan is ScanState.Running, last != null, n)
    }

    private val detailUi: Flow<DetailUi> = combine(detail, sort, layout, selection) { d, s, l, sel ->
        val visible = if (d == null) emptySet() else sel.filterTo(HashSet()) { it in d.sizes }
        DetailUi(d, s, l, visible, if (d == null) 0L else visible.sumOf { d.sizes[it] ?: 0L })
    }

    val state: StateFlow<MessagingUiState> = combine(content, environment, openKey, detailUi) { c, env, key, d ->
        MessagingUiState(
            overview = c?.overview,
            access = env.access,
            scanning = env.scanning,
            scannedOnce = env.scannedOnce,
            notice = env.notice,
            open = key,
            detail = d.detail?.takeIf { it.key == key },
            sort = d.sort,
            layout = d.layout,
            selected = d.selected,
            selectedBytes = d.selectedBytes,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MessagingUiState())

    private var hadMedia = access.state.value.hasAnyMedia()

    fun openGroup(key: MessagingGroupKey) {
        selection.value = emptySet()
        savedStateHandle[KEY_LAYOUT] = ""
        savedStateHandle[KEY_OPEN] = key.encode()
    }

    fun closeGroup() {
        selection.value = emptySet()
        savedStateHandle.set<String?>(KEY_OPEN, null)
    }

    fun setSort(sort: MessagingSort) {
        savedStateHandle[KEY_SORT] = sort.name
    }

    fun setLayout(layout: DetailLayout) {
        savedStateHandle[KEY_LAYOUT] = layout.name
    }

    fun toggle(key: String) = selection.update { if (key in it) it - key else it + key }

    fun selectAll() {
        val listed = detail.value?.items ?: return
        selection.value = listed.mapTo(HashSet()) { it.key }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    fun deletionTargets(): List<DeleteTarget> {
        val listed = detail.value?.items ?: return emptyList()
        val chosen = selection.value
        return listed.filter { it.key in chosen }.map { it.toDeleteTarget() }
    }

    fun onDeleted(outcome: DeletionOutcome) {
        val removed = outcome.removed.mapTo(HashSet()) { it.key }
        if (removed.isNotEmpty()) selection.update { it - removed }
    }

    /** Re-reads permissions and folder grants (they can change in system settings) when the screen resumes. */
    fun refreshAccess() {
        val now = access.refresh()
        val gained = now.hasAnyMedia() && !hadMedia
        hadMedia = now.hasAnyMedia()
        if (gained) scanEngine.start(ScanTrigger.MANUAL)
    }

    /**
     * Where the folder picker should open for [app]: the first media root of the app (modern location first),
     * preferring one where CLEORA already sees that app's files.
     */
    fun initialUriFor(app: MessagingApp): Uri? {
        val roots = MessagingPaths.grantableRoots.filter { it.app == app }
        if (roots.isEmpty()) return null
        val known = content.value?.locations.orEmpty()
        val root = roots.firstOrNull { root -> known.any { it.startsWith(root.relativePath, ignoreCase = true) } } ?: roots.first()
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_DOCUMENTS, "primary:" + root.relativePath)
    }

    fun onFolderPicked(uri: Uri) {
        viewModelScope.launch {
            if (!succeeded { files.addGrant(uri, GrantPurpose.MESSAGING) }) {
                notice.value = MessagingNotice.FAILED
                return@launch
            }
            scanEngine.start(ScanTrigger.MANUAL)
            val covered = treePathOf(uri.toString())?.let(::appsCoveredBy).orEmpty()
            notice.value = if (covered.isEmpty()) MessagingNotice.NOT_MESSAGING_FOLDER else MessagingNotice.ADDED
        }
    }

    fun removeFolder(grant: FolderGrant) {
        viewModelScope.launch {
            if (!succeeded { files.removeGrant(grant.treeUri) }) notice.value = MessagingNotice.REMOVE_FAILED
        }
    }

    fun showNotice(value: MessagingNotice) {
        notice.value = value
    }

    fun dismissNotice() {
        notice.value = null
    }

    fun scan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    private fun AccessState.hasAnyMedia(): Boolean =
        images != MediaAccess.NONE || videos != MediaAccess.NONE || audio != MediaAccess.NONE

    private fun accessUi(state: AccessState, grants: List<FolderGrant>): MessagingAccessUi {
        val folders = grants.mapNotNull { grant ->
            val apps = treePathOf(grant.treeUri)?.let(::appsCoveredBy).orEmpty()
            if (apps.isEmpty() && grant.purpose != GrantPurpose.MESSAGING) null else MessagingFolder(grant, apps)
        }
        return MessagingAccessUi(
            allFiles = state.allFiles,
            folders = folders,
            coveredApps = if (state.allFiles) grantableApps.toSet() else folders.flatMapTo(HashSet()) { it.apps },
            noMedia = !state.hasAnyMedia(),
            partialMedia = state.visualPartial,
        )
    }

    private fun buildContent(items: List<FileItem>): MessagingContent {
        val byKey = LinkedHashMap<MessagingGroupKey, MutableList<FileItem>>()
        val locations = HashSet<String>()
        for (item in items) {
            val info = item.messaging ?: continue
            byKey.getOrPut(MessagingGroupKey(info.app, info.groupKind())) { ArrayList() } += item
            locations += item.location
        }
        val groups = byKey.mapValues { (key, list) ->
            val safe = list.all { it.messaging?.safety == CleanupSafety.SAFE }
            MessagingGroup(
                key = key,
                items = list.sortedByDescending { it.sizeBytes },
                bytes = list.sumOf { it.sizeBytes },
                safety = if (safe) CleanupSafety.SAFE else CleanupSafety.REVIEW,
            )
        }
        val sections = MessagingApp.entries.mapNotNull { app ->
            val appGroups = MessagingGroupKind.entries.mapNotNull { kind -> groups[MessagingGroupKey(app, kind)] }
            if (appGroups.isEmpty()) {
                null
            } else {
                MessagingAppSection(app, appGroups, appGroups.sumOf { it.items.size }, appGroups.sumOf { it.bytes })
            }
        }
        val safeGroups = groups.values.filter { it.safety == CleanupSafety.SAFE }
        val overview = MessagingOverview(
            sections = sections,
            count = sections.sumOf { it.count },
            bytes = sections.sumOf { it.bytes },
            safeCount = safeGroups.sumOf { it.items.size },
            safeBytes = safeGroups.sumOf { it.bytes },
        )
        return MessagingContent(overview, groups, locations)
    }

    private fun buildDetail(content: MessagingContent, key: MessagingGroupKey, sort: MessagingSort): MessagingDetail {
        val group = content.groups[key]
        val items = group?.items.orEmpty()
        val sorted = when (sort) {
            MessagingSort.LARGEST -> items
            MessagingSort.NEWEST -> items.sortedByDescending { it.modifiedMillis }
            MessagingSort.OLDEST -> items.sortedBy { it.modifiedMillis }
        }
        val sizes = HashMap<String, Long>(sorted.size * 2)
        sorted.forEach { sizes[it.key] = it.sizeBytes }
        return MessagingDetail(key, group, sorted, sizes)
    }

    private companion object {
        const val KEY_OPEN = "messaging_open_group"
        const val KEY_SORT = "messaging_sort"
        const val KEY_LAYOUT = "messaging_layout"
    }
}
