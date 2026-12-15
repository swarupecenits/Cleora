package com.swarupchanda.cleora.feature.settings

import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.CleanupHistoryItem
import com.swarupchanda.cleora.data.repository.FilesRepository
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.data.repository.HistoryRepository
import com.swarupchanda.cleora.data.repository.IndexMaintenance
import com.swarupchanda.cleora.data.repository.ScanHistoryItem
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.CleanerSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val access: AccessRepository,
    private val maintenance: IndexMaintenance,
    private val scanEngine: ScanEngine,
    files: FilesRepository,
) : ViewModel() {

    val settings: StateFlow<CleanerSettings?> = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val accessState: StateFlow<AccessState> = access.state
    val grants: StateFlow<List<FolderGrant>> = files.grants.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun update(transform: (CleanerSettings) -> CleanerSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun refreshAccess() {
        access.refresh()
    }

    fun rescan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    fun clearIndex() {
        viewModelScope.launch { maintenance.clearIndex() }
    }

    /** Adds the folder picked in the system picker (e.g. "primary:DCIM/Camera") as an exclusion. */
    fun addExcludedFolder(treeUri: Uri) {
        val id = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
        val relative = id.substringAfter(':', "").trim('/')
        if (relative.isNotEmpty()) addExcludedFolder(relative)
    }

    fun addExcludedFolder(relative: String) {
        val clean = relative.trim().trim('/')
        if (clean.isEmpty()) return
        update { it.copy(excludedFolders = it.excludedFolders + clean) }
    }

    fun removeExcludedFolder(folder: String) = update { it.copy(excludedFolders = it.excludedFolders - folder) }

    fun addExcludedExtension(ext: String) {
        val clean = ext.trim().trimStart('.').lowercase()
        if (clean.isEmpty() || clean.any { !it.isLetterOrDigit() }) return
        update { it.copy(excludedExtensions = it.excludedExtensions + clean) }
    }

    fun removeExcludedExtension(ext: String) = update { it.copy(excludedExtensions = it.excludedExtensions - ext) }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
) : ViewModel() {
    val scans: StateFlow<List<ScanHistoryItem>?> = history.scans().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val cleanups: StateFlow<List<CleanupHistoryItem>?> = history.cleanups().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val totalFreed: StateFlow<Long> = history.totalFreed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun clear() {
        viewModelScope.launch { history.clear() }
    }
}
