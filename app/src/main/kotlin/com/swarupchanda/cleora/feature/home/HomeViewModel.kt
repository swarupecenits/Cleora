package com.swarupchanda.cleora.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.repository.StorageOverview
import com.swarupchanda.cleora.data.repository.StorageRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val scanEngine: ScanEngine,
    private val accessRepository: AccessRepository,
) : ViewModel() {

    val overview: StateFlow<StorageOverview?> =
        storageRepository.overview.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val scanState: StateFlow<ScanState> = scanEngine.state
    val scanTrigger: StateFlow<ScanTrigger> = scanEngine.trigger
    val access: StateFlow<AccessState> = accessRepository.state

    init {
        viewModelScope.launch { storageRepository.refreshDeviceStats() }
    }

    fun startScan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    fun cancelScan() = scanEngine.cancel()

    fun dismissScanResult() = scanEngine.acknowledge()

    /** After a permission dialog: refresh access and start the first scan when access was just granted. */
    fun onPermissionResult() {
        val state = accessRepository.refresh()
        viewModelScope.launch { storageRepository.refreshDeviceStats() }
        if (state.hasAnyVisualMedia && overview.value?.lastScanMillis == null) scanEngine.start(ScanTrigger.MANUAL)
    }

    fun onAccessChanged() {
        accessRepository.refresh()
        viewModelScope.launch { storageRepository.refreshDeviceStats() }
    }
}
