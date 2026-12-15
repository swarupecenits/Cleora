package com.swarupchanda.cleora.feature.clean.files

import android.net.Uri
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
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.domain.model.SizePresets
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import javax.inject.Inject

enum class FileTypeFilter {
    ALL, VIDEOS, IMAGES, AUDIO, DOCUMENTS, PDFS, ARCHIVES, APKS, OTHER;

    fun matches(type: FileType): Boolean = when (this) {
        ALL -> true
        VIDEOS -> type == FileType.VIDEO
        IMAGES -> type == FileType.IMAGE
        AUDIO -> type == FileType.AUDIO
        DOCUMENTS -> type == FileType.DOCUMENT
        PDFS -> type == FileType.PDF
        ARCHIVES -> type == FileType.ARCHIVE
        APKS -> type == FileType.APK
        OTHER -> type == FileType.OTHER
    }
}

enum class FileSort { SIZE, NAME, DATE }

/** One-off messages about folder access, shown as a dismissible banner. */
enum class FolderNotice { ADDED, FAILED, REMOVE_FAILED, PICKER_UNAVAILABLE, SETTINGS_UNAVAILABLE }

data class LargeFilesList(
    /** Files matching the type filter, in display order. */
    val items: List<FileItem>,
    val totalBytes: Long,
    /** Number of files above the threshold for each type filter. */
    val counts: Map<FileTypeFilter, Int>,
    /** Size of every listed file by key, for quick selection totals. */
    val sizes: Map<String, Long>,
)

data class LargeFilesUiState(
    /** Null until the first list arrives. */
    val list: LargeFilesList? = null,
    val filter: FileTypeFilter = FileTypeFilter.ALL,
    val thresholds: List<Long> = emptyList(),
    val threshold: Long = 0L,
    val sort: FileSort = FileSort.SIZE,
    /** Selected keys that are currently listed. */
    val selected: Set<String> = emptySet(),
    val selectedBytes: Long = 0L,
    val access: AccessState = AccessState.NONE,
    val grants: List<FolderGrant> = emptyList(),
    val scanning: Boolean = false,
    /** False until a scan has completed at least once. */
    val scannedOnce: Boolean = true,
    val notice: FolderNotice? = null,
) {
    val noMediaAccess: Boolean
        get() = access.images == MediaAccess.NONE && access.videos == MediaAccess.NONE && access.audio == MediaAccess.NONE
}

private data class Options(val thresholds: List<Long>, val threshold: Long, val filter: FileTypeFilter, val sort: FileSort)

private data class Environment(val access: AccessState, val grants: List<FolderGrant>, val scanning: Boolean, val scannedOnce: Boolean)

@HiltViewModel
class LargeFilesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val files: FilesRepository,
    private val settings: SettingsRepository,
    private val access: AccessRepository,
    private val scanEngine: ScanEngine,
) : ViewModel() {

    private val defaultThreshold: Flow<Long> = settings.settings.map { it.largeFileThresholdBytes }.distinctUntilChanged()

    private val threshold: Flow<Long> = combine(savedStateHandle.getStateFlow(KEY_THRESHOLD, 0L), defaultThreshold) { chosen, default ->
        if (chosen > 0) chosen else default
    }.distinctUntilChanged()

    private val filter: Flow<FileTypeFilter> = savedStateHandle.getStateFlow(KEY_FILTER, FileTypeFilter.ALL.name)
        .map { name -> FileTypeFilter.entries.firstOrNull { it.name == name } ?: FileTypeFilter.ALL }
        .distinctUntilChanged()

    private val sort: Flow<FileSort> = savedStateHandle.getStateFlow(KEY_SORT, FileSort.SIZE.name)
        .map { name -> FileSort.entries.firstOrNull { it.name == name } ?: FileSort.SIZE }
        .distinctUntilChanged()

    private val all: Flow<List<FileItem>> = threshold
        .flatMapLatest { files.largeFiles(it) }
        .map { it.withoutMirrors() }
        .flowOn(Dispatchers.Default)

    private val list: StateFlow<LargeFilesList?> = combine(all, filter, sort) { items, f, s -> buildFileList(items, f, s) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val options: Flow<Options> = combine(threshold, defaultThreshold, filter, sort) { current, default, f, s ->
        Options((SizePresets.largeFile + default + current).filter { it > 0 }.distinct().sorted(), current, f, s)
    }

    private val environment: Flow<Environment> = combine(access.state, files.grants, scanEngine.state, settings.lastScanAt) { a, grants, scan, last ->
        Environment(a, grants, scan is ScanState.Running, last != null)
    }

    private val selection = MutableStateFlow<Set<String>>(emptySet())
    private val notice = MutableStateFlow<FolderNotice?>(null)

    val state: StateFlow<LargeFilesUiState> = combine(list, options, selection, environment, notice) { l, o, sel, env, n ->
        val visible = if (l == null) emptySet() else sel.filterTo(HashSet()) { it in l.sizes }
        LargeFilesUiState(
            list = l,
            filter = o.filter,
            thresholds = o.thresholds,
            threshold = o.threshold,
            sort = o.sort,
            selected = visible,
            selectedBytes = if (l == null) 0L else visible.sumOf { l.sizes[it] ?: 0L },
            access = env.access,
            grants = env.grants,
            scanning = env.scanning,
            scannedOnce = env.scannedOnce,
            notice = n,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LargeFilesUiState())

    private var hadAllFiles = access.state.value.allFiles
    private var hadMedia = access.state.value.hasAnyMedia()

    fun setFilter(filter: FileTypeFilter) {
        savedStateHandle[KEY_FILTER] = filter.name
    }

    fun setThreshold(bytes: Long) {
        savedStateHandle[KEY_THRESHOLD] = bytes
    }

    fun setSort(sort: FileSort) {
        savedStateHandle[KEY_SORT] = sort.name
    }

    fun toggle(key: String) = selection.update { if (key in it) it - key else it + key }

    fun selectAll() {
        val listed = list.value?.items ?: return
        selection.value = listed.mapTo(HashSet()) { it.key }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    fun deletionTargets(): List<DeleteTarget> {
        val listed = list.value?.items ?: return emptyList()
        val chosen = selection.value
        return listed.filter { it.key in chosen }.map { it.toDeleteTarget() }
    }

    fun onDeleted(outcome: DeletionOutcome) {
        val removed = outcome.removed.mapTo(HashSet()) { it.key }
        if (removed.isNotEmpty()) selection.update { it - removed }
    }

    /**
     * Re-reads permissions when the screen resumes (the user may be back from system settings) and indexes files
     * that just became readable, so they show up without a manual scan.
     */
    fun refreshAccess() {
        val now = access.refresh()
        val gainedFiles = now.allFiles && !hadAllFiles
        val gainedMedia = now.hasAnyMedia() && !hadMedia
        hadAllFiles = now.allFiles
        hadMedia = now.hasAnyMedia()
        if (gainedFiles || gainedMedia) scanEngine.start(ScanTrigger.MANUAL)
    }

    fun onFolderPicked(uri: Uri) {
        viewModelScope.launch {
            val added = succeeded { files.addGrant(uri, GrantPurpose.DOCUMENTS) }
            notice.value = if (added) FolderNotice.ADDED else FolderNotice.FAILED
            if (added) scanEngine.start(ScanTrigger.MANUAL)
        }
    }

    fun removeGrant(grant: FolderGrant) {
        viewModelScope.launch {
            if (!succeeded { files.removeGrant(grant.treeUri) }) notice.value = FolderNotice.REMOVE_FAILED
        }
    }

    fun showNotice(value: FolderNotice) {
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

    private fun buildFileList(items: List<FileItem>, filter: FileTypeFilter, sort: FileSort): LargeFilesList {
        val byType = items.groupingBy { it.type }.eachCount()
        val counts = FileTypeFilter.entries.associateWith { f ->
            if (f == FileTypeFilter.ALL) items.size else byType.entries.sumOf { (type, count) -> if (f.matches(type)) count else 0 }
        }
        val filtered = if (filter == FileTypeFilter.ALL) items else items.filter { filter.matches(it.type) }
        val sorted = when (sort) {
            FileSort.SIZE -> filtered.sortedByDescending { it.sizeBytes }
            FileSort.DATE -> filtered.sortedByDescending { it.modifiedMillis }
            FileSort.NAME -> {
                val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
                filtered.sortedWith { a, b -> collator.compare(a.name, b.name) }
            }
        }
        val sizes = HashMap<String, Long>(sorted.size * 2)
        sorted.forEach { sizes[it.key] = it.sizeBytes }
        return LargeFilesList(sorted, sorted.sumOf { it.sizeBytes }, counts, sizes)
    }

    private companion object {
        const val KEY_THRESHOLD = "large_files_threshold"
        const val KEY_FILTER = "large_files_filter"
        const val KEY_SORT = "large_files_sort"
    }
}
