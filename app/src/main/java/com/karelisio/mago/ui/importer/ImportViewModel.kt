package com.karelisio.mago.ui.importer

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.karelisio.mago.data.AppContainer
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.importer.ImportArgs
import com.karelisio.mago.importer.ImportEvent
import com.karelisio.mago.importer.ImportResult
import com.karelisio.mago.importer.PendingImport
import com.karelisio.mago.importer.importDoneMessage
import com.karelisio.mago.importer.pickDefaultTarget
import com.karelisio.mago.ui.MagoViewModel
import com.karelisio.mago.ui.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ce que l'hôte d'import affiche. */
sealed interface ImportScreenState {
    data object Hidden : ImportScreenState

    /** Listes pas encore lues (8 s max) : attente, Annuler possible. */
    data class Loading(val pending: PendingImport, val queuedCount: Int) : ImportScreenState

    data class Confirm(
        val pending: PendingImport,
        val queuedCount: Int,
        val lists: List<ListEntity>,
        val listTypes: List<Category>,
        val itemCategories: List<Category>
    ) : ImportScreenState
}

/** Données lues pour décider (null = première émission de Room pas encore reçue). */
private data class ImportInputs(
    val pending: PendingImport?,
    val queuedCount: Int,
    val lists: List<ListEntity>?,
    val listTypes: List<Category>?,
    val itemCategories: List<Category>?,
    val autoConfirmPref: Boolean,
    val waitExpiredFor: Long?
) {
    /** Sans confirmation seulement si listes ET types de liste sont connus (pas de doublon de liste à l'aveugle). */
    val autoConfirm: Boolean get() = autoConfirmPref && lists != null && listTypes != null
    val listsReady: Boolean get() = lists != null || (pending != null && waitExpiredFor == pending.id)
}

/**
 * Hôte des imports (port de ImportHost dans ImportSheet.tsx) : écran de
 * confirmation, ou application directe si « Importer sans confirmer ». Monté
 * seulement quand une session existe : un import reçu avant l'appairage
 * attend dans la file. Les écritures tournent sur le scope applicatif (un
 * import lancé va au bout même si l'activité disparaît).
 */
class ImportViewModel(private val container: AppContainer) : MagoViewModel() {
    private val coordinator = container.importCoordinator
    private val applier = container.importApplier
    private val repository = container.repository
    private val prefs = container.prefsStore

    private val lists: StateFlow<List<ListEntity>?> = repository.lists.nullUntilFirst()
    private val listTypes: StateFlow<List<Category>?> = repository.categories(CategoryKind.LIST).nullUntilFirst()
    private val itemCategories: StateFlow<List<Category>?> = repository.categories(CategoryKind.ITEM).nullUntilFirst()
    private val waitExpiredFor = MutableStateFlow<Long?>(null)

    /** Un seul import sans confirmation à la fois ; la fin relance la décision (file enchaînée). */
    private val autoRunning = MutableStateFlow(false)

    private val inputs: Flow<ImportInputs> = combine(
        coordinator.queue,
        lists,
        listTypes,
        itemCategories,
        combine(prefs.importAutoConfirm, waitExpiredFor, ::Pair)
    ) { queue, lists, types, categories, (auto, expired) ->
        ImportInputs(queue.pending, queue.queuedCount, lists, types, categories, auto, expired)
    }

    val state: StateFlow<ImportScreenState> = inputs.map { input ->
        val pending = input.pending
        when {
            pending == null || input.autoConfirm -> ImportScreenState.Hidden
            !input.listsReady -> ImportScreenState.Loading(pending, input.queuedCount)
            else -> ImportScreenState.Confirm(
                pending,
                input.queuedCount,
                input.lists.orEmpty(),
                input.listTypes.orEmpty(),
                input.itemCategories.orEmpty()
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ImportScreenState.Hidden)

    val lastImportListId: StateFlow<String?> = prefs.lastImportListId
    val lastListType: StateFlow<String?> = prefs.lastListType

    init {
        // Jamais d'attente infinie des listes : passé ce délai, écran de confirmation quand même.
        viewModelScope.launch {
            coordinator.queue.map { it.pending?.id }.distinctUntilChanged().collectLatest { id ->
                if (id != null) {
                    delay(LISTS_WAIT_MS)
                    waitExpiredFor.value = id
                }
            }
        }
        viewModelScope.launch {
            combine(inputs, autoRunning, ::Pair).collect { (input, running) ->
                val pending = input.pending
                if (pending == null || !input.autoConfirm || running) return@collect
                autoRunning.value = true
                val types = input.listTypes.orEmpty().map { it.name }
                val args = ImportArgs(
                    payload = pending.payload,
                    target = pickDefaultTarget(
                        input.lists.orEmpty(),
                        pending.payload.listName,
                        prefs.lastImportListId.value,
                        "Import ${pending.payload.source}"
                    ),
                    newListType = prefs.lastListType.value?.takeIf { it in types }.orEmpty(),
                    newListPrivate = false,
                    selected = pending.payload.items.indices.toList(),
                    merge = true,
                    knownCategories = input.itemCategories.orEmpty().map { it.name }
                )
                run(pending, args).invokeOnCompletion { autoRunning.value = false }
            }
        }
    }

    /** Articles vivants d'une liste (aperçu des fusions). */
    fun items(listId: String): Flow<List<ItemEntity>> = repository.items(listId)

    /** Annuler sur l'écran de confirmation : rien n'est appliqué, l'import est mémorisé comme traité. */
    fun cancel(pending: PendingImport) = coordinator.clearPending(pending.id)

    fun confirm(pending: PendingImport, args: ImportArgs) {
        run(pending, args)
    }

    private fun run(pending: PendingImport, args: ImportArgs): Job {
        val source = pending.payload.source
        coordinator.clearPending(pending.id)
        return container.appScope.launch {
            try {
                val result = applier.apply(args)
                coordinator.post(ImportEvent.OpenList(result.listId))
                coordinator.post(
                    ImportEvent.Message(importDoneMessage(result.count, source), actionLabel = "Annuler") { undo(result) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Mago", "Import échoué", e)
                coordinator.post(ImportEvent.Message("Import impossible : ${userMessage(e)}"))
            }
        }
    }

    private fun undo(result: ImportResult) {
        container.appScope.launch {
            try {
                applier.undo(result)
                if (result.createdList) coordinator.post(ImportEvent.OpenHome)
                coordinator.post(ImportEvent.Message("Import annulé"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Mago", "Annulation d'import échouée", e)
                coordinator.post(ImportEvent.Message("Annulation impossible"))
            }
        }
    }

    private fun <T> Flow<T>.nullUntilFirst(): StateFlow<T?> =
        map<T, T?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private companion object {
        const val LISTS_WAIT_MS = 8_000L
    }
}
