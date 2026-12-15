package com.swarupchanda.cleora

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.StorageRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.domain.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppUiState(
    val themeMode: ThemeMode,
    val dynamicColor: Boolean,
    val onboardingCompleted: Boolean,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val access: AccessRepository,
    private val storage: StorageRepository,
    private val scanEngine: ScanEngine,
) : ViewModel() {

    /** Null until preferences are loaded (the splash screen stays up meanwhile). */
    val uiState: StateFlow<AppUiState?> = settings.settings
        .map { AppUiState(it.themeMode, it.dynamicColor, it.onboardingCompleted) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Permissions can change while CLEORA is in the background, so re-check them and refresh numbers. The scan
     * engine also picks up media that changed and access granted or revoked meanwhile.
     */
    fun onResume() {
        access.refresh()
        viewModelScope.launch { storage.refreshDeviceStats() }
        scanEngine.refreshIfStale()
    }

    fun completeOnboarding() {
        viewModelScope.launch { settings.update { it.copy(onboardingCompleted = true) } }
    }
}
