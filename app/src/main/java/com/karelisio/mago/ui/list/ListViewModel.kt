package com.karelisio.mago.ui.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.karelisio.mago.data.AppContainer
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.repo.QuantityInput
import com.karelisio.mago.data.repo.parseQuantity
import com.karelisio.mago.data.sync.SyncStatus
import com.karelisio.mago.ui.MagoViewModel
import com.karelisio.mago.ui.plural
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ListUiState(
    val loading: Boolean = true,
    val list: ListEntity? = null,
    val content: ListContent = ListContent(emptyList(), emptyList()),
    val itemCategories: List<Category> = emptyList(),
    val memberId: String? = null,
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val pending: Int = 0
) {
    /** Liste supprimée (ici, par l'autre personne, ou refusée) : l'écran se ferme. */
    val missing: Boolean get() = !loading && list == null
    val isOwner: Boolean get() = list != null && list.ownerId == memberId
}

/** Catégorie retenue pour la saisie rapide : la mémorisée si elle existe encore, sinon aucune. */
fun effectiveCategory(selected: String?, categories: List<Category>): String? =
    selected?.takeIf { name -> categories.any { it.name == name } }

class ListViewModel(container: AppContainer, private val listId: String) : MagoViewModel() {
    private val repository = container.repository
    private val syncManager = container.syncManager
    private val prefs = container.prefsStore

    private val syncFlow = combine(syncManager.status, syncManager.pendingCount) { status, pending -> status to pending }

    /** Articles tout juste (dé)cochés gardés à leur place d'affichage (voir [holdOnToggle]). */
    private val held = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val holdJobs = mutableMapOf<String, Job>()

    private val itemsFlow = combine(repository.items(listId), held) { items, holds -> groupItems(items, held = holds) }

    val state: StateFlow<ListUiState> = combine(
        repository.list(listId),
        itemsFlow,
        repository.categories(CategoryKind.ITEM),
        container.sessionStore.session,
        syncFlow
    ) { list, content, categories, session, sync ->
        ListUiState(
            loading = false,
            list = list,
            content = content,
            itemCategories = categories,
            memberId = session?.memberId,
            syncStatus = sync.first,
            pending = sync.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListUiState())

    private val _justAdded = MutableStateFlow<String?>(null)

    /** Id du dernier article ajouté par la saisie rapide (animation d'apparition, défilement). */
    val justAdded: StateFlow<String?> = _justAdded.asStateFlow()

    fun consumeJustAdded(itemId: String) {
        _justAdded.compareAndSet(itemId, null)
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    // --- Saisie rapide (état Compose : mise à jour synchrone des champs) ----

    var quickName by mutableStateOf("")
        private set
    var quickQty by mutableStateOf("")
        private set
    var quickUnit by mutableStateOf("")
        private set

    /** Catégorie choisie (mémorisée entre les écrans et les lancements). */
    val quickCategory: StateFlow<String?> = prefs.lastItemCategory

    val quickQtyError: Boolean get() = parseQuantity(quickQty) is QuantityInput.Invalid

    fun onQuickNameChange(value: String) {
        quickName = value
    }

    fun onQuickQtyChange(value: String) {
        quickQty = value
    }

    fun onQuickUnitChange(value: String) {
        quickUnit = value
    }

    /** Puce de catégorie : un second appui la désélectionne (aucune catégorie possible). */
    fun onQuickCategoryToggle(name: String) {
        prefs.setLastItemCategory(if (prefs.lastItemCategory.value == name) null else name)
    }

    /** Ajoute l'article saisi ; renvoie false si la saisie est incomplète ou invalide. */
    fun addQuickItem(): Boolean {
        val name = quickName.trim()
        if (name.isEmpty()) return false
        val qty = when (val parsed = parseQuantity(quickQty)) {
            is QuantityInput.Valid -> parsed.value
            QuantityInput.Invalid -> {
                showMessage(INVALID_QTY)
                return false
            }
        }
        val unit = quickUnit
        val category = effectiveCategory(prefs.lastItemCategory.value, state.value.itemCategories)
        quickName = ""
        quickQty = ""
        quickUnit = ""
        launchAction { _justAdded.value = repository.addItem(listId, name, qty, unit, category).id }
        return true
    }

    // --- Articles ---------------------------------------------------------

    /**
     * Coche / décoche : écrit tout de suite (Room, file de sync, widget), mais
     * garde l'article affiché à sa place pendant [settleMillis] ms pour laisser
     * voir la coche avant qu'il glisse vers sa section (0 = déplacement immédiat).
     */
    fun toggle(itemId: String, settleMillis: Long = 0L) {
        if (settleMillis > 0) {
            val displayed = held.value[itemId] ?: state.value.content.let { content ->
                when {
                    content.checked.any { it.id == itemId } -> true
                    content.groups.any { group -> group.items.any { it.id == itemId } } -> false
                    else -> null
                }
            }
            if (displayed != null) {
                held.update { holdOnToggle(it, itemId, displayed) }
                holdJobs.remove(itemId)?.cancel()
                holdJobs[itemId] = viewModelScope.launch {
                    delay(settleMillis)
                    held.update { it - itemId }
                    holdJobs.remove(itemId)
                }
            }
        }
        launchAction { repository.toggleItem(itemId) }
    }

    fun editItem(itemId: String, name: String, qty: Double?, unit: String, category: String?) =
        launchAction { repository.editItem(itemId, name, qty, unit, category) }

    fun deleteItem(itemId: String) = launchAction { repository.deleteItem(itemId) }

    fun clearCompleted() = launchAction {
        val count = repository.clearCompleted(listId)
        if (count > 0) showMessage(plural(count, "article coché retiré", "articles cochés retirés"))
    }

    // --- Liste ------------------------------------------------------------

    fun renameList(name: String) = launchAction { repository.renameList(listId, name) }

    fun deleteList() = launchAction { repository.deleteList(listId) }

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

    companion object {
        const val INVALID_QTY = "Quantité invalide (ex. 2 ou 1,5)."
    }
}
