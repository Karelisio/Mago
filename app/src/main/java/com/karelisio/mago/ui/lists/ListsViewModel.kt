package com.karelisio.mago.ui.lists

import androidx.lifecycle.viewModelScope
import com.karelisio.mago.data.AppContainer
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.repo.ListSection
import com.karelisio.mago.data.sync.SyncStatus
import com.karelisio.mago.ui.MagoViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ListsUiState(
    val loading: Boolean = true,
    val sections: List<ListSection> = emptyList(),
    /** Articles restants (non cochés) par id de liste. */
    val remaining: Map<String, Int> = emptyMap(),
    val listTypes: List<Category> = emptyList(),
    val memberId: String? = null,
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val pending: Int = 0
) {
    val isEmpty: Boolean get() = !loading && sections.isEmpty()
}

class ListsViewModel(container: AppContainer) : MagoViewModel() {
    private val repository = container.repository
    private val syncManager = container.syncManager
    private val prefs = container.prefsStore

    private val syncFlow = combine(syncManager.status, syncManager.pendingCount) { status, pending -> status to pending }

    val state: StateFlow<ListsUiState> = combine(
        repository.listSections,
        repository.remainingCounts,
        repository.categories(CategoryKind.LIST),
        container.sessionStore.session,
        syncFlow
    ) { sections, remaining, types, session, sync ->
        ListsUiState(
            loading = false,
            sections = sections,
            remaining = remaining,
            listTypes = types,
            memberId = session?.memberId,
            syncStatus = sync.first,
            pending = sync.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListsUiState())

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Dernier type choisi à la création (s'il existe encore, sinon aucun). */
    val lastListType: StateFlow<String?> = prefs.lastListType

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                syncManager.flush()
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun syncNow() = syncManager.requestSync()

    fun createList(name: String, type: String, isPrivate: Boolean) = launchAction {
        repository.createList(name, type, isPrivate)
        prefs.setLastListType(type.ifEmpty { null })
    }

    fun renameList(id: String, name: String) = launchAction { repository.renameList(id, name) }

    /** Refus du serveur (pas propriétaire) : la liste réapparaît d'elle-même à la sync suivante. */
    fun deleteList(id: String) = launchAction { repository.deleteList(id) }

    /** Fin d'un glisser-déposer : position [newIndex] dans sa section. */
    fun moveList(id: String, newIndex: Int) = launchAction { repository.moveList(id, newIndex) }
}
