package com.swarupchanda.cleora.feature.clean.duplicates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.repository.AnalysisRepository
import com.swarupchanda.cleora.domain.model.DuplicateGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class DuplicateSort { MOST_SPACE, MOST_COPIES, NEWEST }

data class DuplicatesContent(
    /** Groups in the chosen order; items keeper first. */
    val groups: List<DuplicateGroup>,
    /** Copies beyond the one kept in each group. */
    val duplicateCopies: Int,
    val reclaimableBytes: Long,
)

data class DuplicateSelection(
    val count: Int = 0,
    val bytes: Long = 0,
    /** Groups in which every copy is selected: deleting them would remove the photo or video entirely. */
    val wipedGroups: Int = 0,
)

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    analysis: AnalysisRepository,
    private val accessRepository: AccessRepository,
) : ViewModel() {

    private val _sort = MutableStateFlow(DuplicateSort.MOST_SPACE)
    val sort: StateFlow<DuplicateSort> = _sort.asStateFlow()

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())

    /** Selected media ids. May briefly contain ids that left the index; [selection] only counts current ones. */
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    val content: StateFlow<DuplicatesContent?> = combine(analysis.duplicates, _sort) { groups, sort -> groups?.let { contentOf(it, sort) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val selection: StateFlow<DuplicateSelection> = combine(content, _selected) { content, ids -> selectionOf(content, ids) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), DuplicateSelection())

    val access: StateFlow<AccessState> = accessRepository.state

    fun refreshAccess() {
        accessRepository.refresh()
    }

    fun setSort(sort: DuplicateSort) {
        _sort.value = sort
    }

    fun toggle(id: Long) = _selected.update { if (id in it) it - id else it + id }

    /** Selects every copy except the suggested keeper, which is deselected. */
    fun keepOne(group: DuplicateGroup) = _selected.update { current ->
        current - group.keeperId + group.items.asSequence().filter { it.id != group.keeperId }.map { it.id }
    }

    /** "Keep one each": selects every duplicate copy and makes sure each keeper stays unselected. */
    fun selectAllDuplicates() {
        val groups = content.value?.groups ?: return
        _selected.update { current ->
            val result = current.toHashSet()
            groups.forEach { group ->
                result.remove(group.keeperId)
                group.items.forEach { if (it.id != group.keeperId) result.add(it.id) }
            }
            result
        }
    }

    /** Deselects the keeper of every group whose copies are all selected. */
    fun keepOneOfEachWiped() {
        val groups = content.value?.groups ?: return
        _selected.update { current ->
            val keepers = groups.filter { group -> group.items.all { it.id in current } }.map { it.keeperId }
            current - keepers.toSet()
        }
    }

    fun clear() {
        _selected.value = emptySet()
    }

    /** Drops deleted items from the selection; anything the user declined stays selected. */
    fun onDeleted(removedIds: Collection<Long>) = _selected.update { it - removedIds.toSet() }

    /** Groups whose copies are all selected right now, computed from the latest state (not the async summary). */
    fun wipedGroupCount(): Int {
        val ids = _selected.value
        if (ids.isEmpty()) return 0
        return content.value?.groups?.count { group -> group.items.all { it.id in ids } } ?: 0
    }

    fun selectedTargets(): List<DeleteTarget> {
        val ids = _selected.value
        val groups = content.value?.groups ?: return emptyList()
        return groups.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.id in ids }
            .distinctBy { it.id }
            .map { it.toDeleteTarget() }
            .toList()
    }

    private fun contentOf(groups: List<DuplicateGroup>, sort: DuplicateSort): DuplicatesContent {
        val sorted = when (sort) {
            // The repository already orders groups by reclaimable space.
            DuplicateSort.MOST_SPACE -> groups
            DuplicateSort.MOST_COPIES -> groups
                .map { it to it.reclaimableBytes }
                .sortedWith(compareByDescending<Pair<DuplicateGroup, Long>> { it.first.copyCount }.thenByDescending { it.second })
                .map { it.first }
            DuplicateSort.NEWEST -> groups
                .map { group -> group to group.items.maxOf { it.captureTimeMillis } }
                .sortedByDescending { it.second }
                .map { it.first }
        }
        return DuplicatesContent(
            groups = sorted,
            duplicateCopies = groups.sumOf { it.copyCount - 1 },
            reclaimableBytes = groups.sumOf { it.reclaimableBytes },
        )
    }

    private fun selectionOf(content: DuplicatesContent?, ids: Set<Long>): DuplicateSelection {
        if (content == null || ids.isEmpty()) return DuplicateSelection()
        var count = 0
        var bytes = 0L
        var wiped = 0
        val seen = HashSet<Long>()
        for (group in content.groups) {
            var selectedInGroup = 0
            for (item in group.items) {
                if (item.id !in ids) continue
                selectedInGroup++
                if (seen.add(item.id)) {
                    count++
                    bytes += item.sizeBytes
                }
            }
            if (selectedInGroup == group.items.size) wiped++
        }
        return DuplicateSelection(count, bytes, wiped)
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}
