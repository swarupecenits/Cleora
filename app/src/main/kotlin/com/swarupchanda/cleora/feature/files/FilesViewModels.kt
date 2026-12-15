package com.swarupchanda.cleora.feature.files

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.DirectoryEntry
import com.swarupchanda.cleora.data.repository.DirectoryListing
import com.swarupchanda.cleora.data.repository.FilesRepository
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.data.repository.GrantPurpose
import com.swarupchanda.cleora.data.repository.StorageOverview
import com.swarupchanda.cleora.data.repository.StorageRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.ui.navigation.FileBrowserRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FilesViewModel @Inject constructor(
    storage: StorageRepository,
    private val files: FilesRepository,
    private val access: AccessRepository,
    private val scanEngine: ScanEngine,
    settings: SettingsRepository,
) : ViewModel() {

    val overview: StateFlow<StorageOverview?> = storage.overview.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val accessState: StateFlow<AccessState> = access.state
    val grants: StateFlow<List<FolderGrant>> = files.grants.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val largest: StateFlow<List<FileItem>?> = settings.settings
        .map { it.largeFileThresholdBytes }
        .flatMapLatest { files.largeFiles(it) }
        .map { it.take(5) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recent: StateFlow<List<FileItem>?> = files.recentFiles(8)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshAccess() {
        access.refresh()
    }

    fun addFolder(uri: Uri) {
        viewModelScope.launch {
            files.addGrant(uri, GrantPurpose.OTHER)
            scanEngine.start(ScanTrigger.MANUAL)
        }
    }

    fun removeFolder(treeUri: String) {
        viewModelScope.launch { files.removeGrant(treeUri) }
    }

    fun rescan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }
}

enum class BrowserSort { NAME, SIZE, DATE }

data class BrowserState(
    val loading: Boolean = true,
    val listing: DirectoryListing? = null,
    val noAccess: Boolean = false,
    val sort: BrowserSort = BrowserSort.NAME,
    val selected: Set<String> = emptySet(),
) {
    val entries: List<DirectoryEntry>
        get() {
            val all = listing?.entries.orEmpty()
            val folders = all.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val files = all.filterNot { it.isDirectory }.let { list ->
                when (sort) {
                    BrowserSort.NAME -> list.sortedBy { it.name.lowercase() }
                    BrowserSort.SIZE -> list.sortedByDescending { it.sizeBytes }
                    BrowserSort.DATE -> list.sortedByDescending { it.modifiedMillis }
                }
            }
            return folders + files
        }

    val selectedBytes: Long get() = listing?.entries.orEmpty().filter { it.path in selected }.sumOf { it.sizeBytes }
}

@HiltViewModel
class FileBrowserViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val files: FilesRepository,
) : ViewModel() {
    private val path: String? = savedStateHandle.toRoute<FileBrowserRoute>().path

    private val _state = MutableStateFlow(BrowserState())
    val state: StateFlow<BrowserState> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            val listing = files.listDirectory(path)
            _state.update { it.copy(loading = false, listing = listing, noAccess = listing == null, selected = it.selected.filterTo(HashSet()) { p -> listing?.entries?.any { e -> e.path == p } == true }) }
        }
    }

    fun setSort(sort: BrowserSort) = _state.update { it.copy(sort = sort) }

    fun toggle(path: String) = _state.update { s ->
        s.copy(selected = if (path in s.selected) s.selected - path else s.selected + path)
    }

    fun selectAllFiles() = _state.update { s -> s.copy(selected = s.listing?.entries.orEmpty().filterNot { it.isDirectory }.map { it.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }
}
