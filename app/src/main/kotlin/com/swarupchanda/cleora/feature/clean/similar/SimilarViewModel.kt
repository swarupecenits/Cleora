package com.swarupchanda.cleora.feature.clean.similar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.AnalysisRepository
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.model.SimilarSensitivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class SimilarContent(
    /** Groups, most recent moment first; members suggested keeper first. */
    val groups: List<SimilarGroup>,
    val photoCount: Int,
    /** Space freed by keeping only the suggested best photo of every group. */
    val reclaimableBytes: Long,
)

data class SimilarSelection(
    val count: Int = 0,
    val bytes: Long = 0,
    /** Groups in which every photo is selected, so nothing of that moment would be kept. */
    val wipedGroups: Int = 0,
)

@HiltViewModel
class SimilarViewModel @Inject constructor(
    private val analysis: AnalysisRepository,
    private val settings: SettingsRepository,
    private val accessRepository: AccessRepository,
) : ViewModel() {

    val sensitivity: StateFlow<SimilarSensitivity?> = settings.settings
        .map { it.similarSensitivity }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val _updating = MutableStateFlow(false)

    /** True between a sensitivity change and the arrival of the recomputed groups. */
    val updating: StateFlow<Boolean> = _updating.asStateFlow()
    private var updateJob: Job? = null

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    val content: StateFlow<SimilarContent?> = analysis.similar
        .map { groups -> groups?.let(::contentOf) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val selection: StateFlow<SimilarSelection> = combine(content, _selected) { content, ids -> selectionOf(content, ids) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), SimilarSelection())

    val access: StateFlow<AccessState> = accessRepository.state

    fun refreshAccess() {
        accessRepository.refresh()
    }

    /** Saves the new sensitivity; the analysis recomputes the groups automatically. */
    fun setSensitivity(value: SimilarSensitivity) {
        if (value == sensitivity.value) return
        val before = analysis.similar.value
        _updating.value = true
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            settings.update { it.copy(similarSensitivity = value) }
            // An identical result is not re-emitted, so stop waiting after a while.
            withTimeoutOrNull(UPDATE_TIMEOUT) { analysis.similar.first { it !== before } }
            _updating.value = false
        }
    }

    fun toggle(id: Long) = _selected.update { if (id in it) it - id else it + id }

    /** Selects every photo of the group except the suggested best one, which is deselected. */
    fun keepBest(group: SimilarGroup) = _selected.update { current ->
        current - group.suggestedKeeperId + group.members.asSequence().map { it.item.id }.filter { it != group.suggestedKeeperId }
    }

    fun selectAllButBest() {
        val groups = content.value?.groups ?: return
        _selected.update { current ->
            val result = current.toHashSet()
            groups.forEach { group ->
                result.remove(group.suggestedKeeperId)
                group.members.forEach { if (it.item.id != group.suggestedKeeperId) result.add(it.item.id) }
            }
            result
        }
    }

    fun clear() {
        _selected.value = emptySet()
    }

    fun onDeleted(removedIds: Collection<Long>) = _selected.update { it - removedIds.toSet() }

    fun selectedTargets(): List<DeleteTarget> {
        val ids = _selected.value
        val groups = content.value?.groups ?: return emptyList()
        return groups.asSequence()
            .flatMap { group -> group.members.asSequence().map { it.item } }
            .filter { it.id in ids }
            .distinctBy { it.id }
            .map { it.toDeleteTarget() }
            .toList()
    }

    private fun contentOf(groups: List<SimilarGroup>) = SimilarContent(
        groups = groups,
        photoCount = groups.sumOf { it.members.size },
        reclaimableBytes = groups.sumOf { it.reclaimableBytes },
    )

    private fun selectionOf(content: SimilarContent?, ids: Set<Long>): SimilarSelection {
        if (content == null || ids.isEmpty()) return SimilarSelection()
        var count = 0
        var bytes = 0L
        var wiped = 0
        val seen = HashSet<Long>()
        for (group in content.groups) {
            var selectedInGroup = 0
            for (member in group.members) {
                val item = member.item
                if (item.id !in ids) continue
                selectedInGroup++
                if (seen.add(item.id)) {
                    count++
                    bytes += item.sizeBytes
                }
            }
            if (selectedInGroup == group.members.size) wiped++
        }
        return SimilarSelection(count, bytes, wiped)
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
        const val UPDATE_TIMEOUT = 6_000L
    }
}
