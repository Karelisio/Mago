package com.karelisio.mago.data.repo

import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.RefusedException
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.model.isoTimestamp
import com.karelisio.mago.data.sync.SyncQueue
import com.karelisio.mago.importer.ImportTarget
import com.karelisio.mago.importer.PlannedEntry
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Seul point d'écriture des données : chaque modification met à jour Room ET
 * la file de sync dans une même transaction, puis demande une sync en
 * arrière-plan. Les lectures (Flow) ne touchent que Room — affichage
 * immédiat, hors ligne compris.
 *
 * Règles reprises de `useLists.ts`, `useItems.ts`, `useCategories.ts`.
 */
class MagoRepository(
    private val db: MagoDatabase,
    private val queue: SyncQueue,
    private val memberId: () -> String?,
    private val requestSync: () -> Unit
) {
    private val collator = frenchCollator()

    // --- Lectures ---------------------------------------------------------

    /** Listes vivantes par `created_at` croissant (le widget prend la première par défaut). */
    val lists: Flow<List<ListEntity>> = db.listDao().observeLive()

    /** Listes groupées par type pour l'écran des listes. */
    val listSections: Flow<List<ListSection>> = lists.map { groupListsByType(it, collator) }

    fun list(id: String): Flow<ListEntity?> = db.listDao().observe(id)

    /** Articles restants (vivants, non cochés) par id de liste ; absente = 0. */
    val remainingCounts: Flow<Map<String, Int>> =
        db.itemDao().observeRemainingCounts().map { rows -> rows.associate { it.listId to it.remaining } }

    /** Articles vivants d'une liste, triés (catégorie puis nom). */
    fun items(listId: String): Flow<List<ItemEntity>> =
        db.itemDao().observeLive(listId).map { it.sortedWith(itemComparator(collator)) }

    fun categories(kind: CategoryKind): Flow<List<Category>> {
        val source = when (kind) {
            CategoryKind.LIST -> db.categoryDao().observeLiveListCategories()
            CategoryKind.ITEM -> db.categoryDao().observeLiveItemCategories()
        }
        return source.map { sortCategories(it, collator) }
    }

    // --- Listes -----------------------------------------------------------

    /** Nouvelle liste, en fin de sa section (type "" = sans type). */
    suspend fun createList(name: String, type: String = "", isPrivate: Boolean = false): ListEntity {
        val me = requireMember()
        val cleanName = requireName(name)
        return write { insertList(cleanName, type, isPrivate, me, isoTimestamp()) }
    }

    /** À appeler dans [write] : nouvelle liste en fin de sa section. */
    private suspend fun insertList(name: String, type: String, isPrivate: Boolean, me: String, now: String): ListEntity {
        val position = db.listDao().maxPosition(type)?.plus(1) ?: 0
        return ListEntity(
            id = newId(),
            name = name,
            type = type,
            position = position,
            isPrivate = isPrivate,
            ownerId = me,
            createdAt = now,
            updatedAt = now,
            deletedAt = null
        ).also { saveList(it) }
    }

    suspend fun renameList(id: String, name: String) {
        val cleanName = requireName(name)
        write {
            val list = db.listDao().get(id) ?: return@write
            saveList(list.copy(name = cleanName, updatedAt = isoTimestamp()))
        }
    }

    /** Échange la position de deux listes (boutons monter/descendre) : même `updated_at`, A puis B en file. */
    suspend fun swapPositions(aId: String, bId: String) {
        write {
            val a = db.listDao().get(aId) ?: return@write
            val b = db.listDao().get(bId) ?: return@write
            val now = isoTimestamp()
            saveList(a.copy(position = b.position, updatedAt = now))
            saveList(b.copy(position = a.position, updatedAt = now))
        }
    }

    /**
     * Déplace une liste à [newIndex] dans sa section : les positions existantes
     * de la section sont redistribuées entre les listes déplacées (pas de
     * renumérotation globale) ; seules les listes dont la position change
     * partent en file.
     */
    suspend fun moveList(id: String, newIndex: Int) {
        write {
            val list = db.listDao().get(id)?.takeIf { it.deletedAt == null } ?: return@write
            val section = groupListsByType(db.listDao().live(), collator)
                .firstOrNull { it.type == list.type }?.lists ?: return@write
            val from = section.indexOfFirst { it.id == id }
            val to = newIndex.coerceIn(0, section.lastIndex)
            if (from == -1 || from == to) return@write
            val positions = section.map { it.position }
            val reordered = section.toMutableList().apply { add(to, removeAt(from)) }
            val now = isoTimestamp()
            reordered.forEachIndexed { index, entry ->
                if (entry.position != positions[index]) {
                    saveList(entry.copy(position = positions[index], updatedAt = now))
                }
            }
        }
    }

    /** Suppression douce (propriétaire seulement) ; ses articles sont masqués avec elle. */
    suspend fun deleteList(id: String) {
        val me = requireMember()
        write {
            val list = db.listDao().get(id) ?: return@write
            if (list.ownerId != me) throw RefusedException(DELETE_LIST_REFUSED)
            val now = isoTimestamp()
            saveList(list.copy(deletedAt = now, updatedAt = now))
        }
    }

    // --- Articles ---------------------------------------------------------

    suspend fun addItem(
        listId: String,
        name: String,
        qty: Double? = null,
        unit: String? = null,
        category: String? = null
    ): ItemEntity {
        val me = requireMember()
        val cleanName = requireName(name)
        val now = isoTimestamp()
        val item = ItemEntity(
            id = newId(),
            listId = listId,
            name = cleanName,
            qty = qty,
            unit = unit.blankToNull(),
            category = category.blankToNull(),
            note = null,
            recipeTitle = null,
            completed = false,
            addedBy = me,
            lastModifiedBy = me,
            createdAt = now,
            updatedAt = now,
            deletedAt = null
        )
        write { saveItem(item) }
        return item
    }

    suspend fun toggleItem(id: String) {
        val me = requireMember()
        write {
            val item = db.itemDao().get(id) ?: return@write
            saveItem(item.copy(completed = !item.completed, lastModifiedBy = me, updatedAt = isoTimestamp()))
        }
    }

    suspend fun editItem(id: String, name: String, qty: Double?, unit: String?, category: String?) {
        val me = requireMember()
        val cleanName = requireName(name)
        write {
            val item = db.itemDao().get(id) ?: return@write
            saveItem(
                item.copy(
                    name = cleanName,
                    qty = qty,
                    unit = unit.blankToNull(),
                    category = category.blankToNull(),
                    lastModifiedBy = me,
                    updatedAt = isoTimestamp()
                )
            )
        }
    }

    /** Suppression douce d'un article (feuille d'édition). */
    suspend fun deleteItem(id: String) {
        val me = requireMember()
        write {
            val item = db.itemDao().get(id)?.takeIf { it.deletedAt == null } ?: return@write
            val now = isoTimestamp()
            saveItem(item.copy(deletedAt = now, lastModifiedBy = me, updatedAt = now))
        }
    }

    /** Suppression douce de tous les articles cochés de la liste ; renvoie leur nombre. */
    suspend fun clearCompleted(listId: String): Int {
        val me = requireMember()
        return write {
            val checked = db.itemDao().liveCompleted(listId)
            val now = isoTimestamp()
            for (item in checked) {
                saveItem(item.copy(deletedAt = now, lastModifiedBy = me, updatedAt = now))
            }
            checked.size
        }
    }

    // --- Import externe ---------------------------------------------------

    /**
     * Applique un import (port de useApplyImport.ts) en une transaction :
     * liste neuve si [target] est [ImportTarget.New], puis fusions et ajouts
     * calculés par [plan] à partir des articles vivants de la liste cible,
     * mis en file dans cet ordre (liste d'abord). Un seul `now` pour toutes
     * les écritures.
     */
    suspend fun applyImport(
        target: ImportTarget,
        newListType: String,
        newListPrivate: Boolean,
        plan: (existing: List<ItemEntity>) -> List<PlannedEntry>
    ): ImportBatch {
        val me = requireMember()
        return write {
            val now = isoTimestamp()
            val createdList: ListEntity?
            val listId: String
            val existing: List<ItemEntity>
            when (target) {
                is ImportTarget.New -> {
                    createdList = insertList(requireName(target.name), newListType, newListPrivate, me, now)
                    listId = createdList.id
                    existing = emptyList()
                }
                is ImportTarget.Existing -> {
                    val list = db.listDao().get(target.listId)?.takeIf { it.deletedAt == null }
                        ?: throw RefusedException(IMPORT_LIST_GONE)
                    createdList = null
                    listId = list.id
                    existing = db.itemDao().live(listId)
                }
            }
            val added = mutableListOf<ItemEntity>()
            val merged = mutableListOf<MergedItem>()
            for (entry in plan(existing)) {
                when (entry) {
                    is PlannedEntry.Add -> added += ItemEntity(
                        id = newId(),
                        listId = listId,
                        name = entry.name,
                        qty = entry.qty,
                        unit = entry.unit,
                        category = entry.category,
                        note = entry.note,
                        recipeTitle = entry.recipeTitle,
                        completed = false,
                        addedBy = me,
                        lastModifiedBy = me,
                        createdAt = now,
                        updatedAt = now,
                        deletedAt = null
                    )
                    is PlannedEntry.Merge -> merged += MergedItem(
                        before = entry.existing,
                        after = entry.existing.copy(
                            qty = entry.qty,
                            category = entry.category,
                            note = entry.note,
                            recipeTitle = entry.recipeTitle,
                            lastModifiedBy = me,
                            updatedAt = now
                        )
                    )
                }
            }
            for (item in merged.map { it.after } + added) saveItem(item)
            ImportBatch(listId, createdList, merged, added)
        }
    }

    /**
     * Annule un import : liste créée par l'import → suppression douce de la
     * liste (ses articles disparaissent avec elle) ; sinon suppression douce
     * des ajouts et retour des lignes fusionnées à leurs valeurs d'avant
     * (nouveau `updated_at`).
     */
    suspend fun undoImport(batch: ImportBatch) {
        batch.createdList?.let {
            deleteList(it.id)
            return
        }
        val me = requireMember()
        write {
            val at = isoTimestamp()
            for (row in batch.added) {
                val current = db.itemDao().get(row.id)?.takeIf { it.deletedAt == null } ?: continue
                saveItem(current.copy(deletedAt = at, lastModifiedBy = me, updatedAt = at))
            }
            for ((before) in batch.merged) {
                val current = db.itemDao().get(before.id) ?: before
                saveItem(
                    current.copy(
                        qty = before.qty,
                        category = before.category,
                        note = before.note,
                        recipeTitle = before.recipeTitle,
                        lastModifiedBy = me,
                        updatedAt = at
                    )
                )
            }
        }
    }

    // --- Catégories -------------------------------------------------------

    /** Nouvelle catégorie (nom nettoyé) ; refusée si le nom existe déjà (casse et accents ignorés). */
    suspend fun addCategory(kind: CategoryKind, name: String): Category {
        val me = requireMember()
        val cleanName = requireName(name)
        return write {
            val existing = liveCategories(kind)
            if (isDuplicateCategory(cleanName, existing, collator)) {
                throw RefusedException("« $cleanName » existe déjà.")
            }
            val now = isoTimestamp()
            Category(
                id = newId(),
                name = cleanName,
                createdBy = me,
                createdAt = now,
                updatedAt = now,
                deletedAt = null
            ).also { saveCategory(kind, it) }
        }
    }

    suspend fun deleteCategory(kind: CategoryKind, id: String) {
        write {
            val category = when (kind) {
                CategoryKind.LIST -> db.categoryDao().getListCategory(id)
                CategoryKind.ITEM -> db.categoryDao().getItemCategory(id)
            } ?: return@write
            if (category.deletedAt != null) return@write
            val now = isoTimestamp()
            saveCategory(kind, category.copy(deletedAt = now, updatedAt = now))
        }
    }

    // --- Interne ----------------------------------------------------------

    /** Écriture locale + mise en file dans une transaction, puis sync en arrière-plan. */
    private suspend fun <T> write(block: suspend () -> T): T {
        val result = db.transactionRunner.inTransaction(block)
        requestSync()
        return result
    }

    private suspend fun saveList(list: ListEntity) {
        db.listDao().upsert(listOf(list))
        queue.enqueue(SyncTable.LISTS, toJson(list, ListEntity.serializer()))
    }

    private suspend fun saveItem(item: ItemEntity) {
        db.itemDao().upsert(listOf(item))
        queue.enqueue(SyncTable.ITEMS, toJson(item, ItemEntity.serializer()))
    }

    private suspend fun saveCategory(kind: CategoryKind, category: Category) {
        when (kind) {
            CategoryKind.LIST -> db.categoryDao().upsertListCategories(listOf(category))
            CategoryKind.ITEM -> db.categoryDao().upsertItemCategories(listOf(category))
        }
        queue.enqueue(kind.table, toJson(category, Category.serializer()))
    }

    private suspend fun liveCategories(kind: CategoryKind): List<Category> = when (kind) {
        CategoryKind.LIST -> db.categoryDao().liveListCategories()
        CategoryKind.ITEM -> db.categoryDao().liveItemCategories()
    }

    private fun <T> toJson(value: T, serializer: KSerializer<T>): JsonObject =
        MagoJson.encodeToJsonElement(serializer, value).jsonObject

    private fun requireMember(): String = memberId() ?: throw IllegalStateException("Appareil non appairé")

    private fun requireName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw RefusedException(EMPTY_NAME)
        return trimmed
    }

    private fun String?.blankToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

    private fun newId(): String = UUID.randomUUID().toString()

    companion object {
        const val DELETE_LIST_REFUSED = "Seule la personne qui a créé cette liste peut la supprimer."
        const val EMPTY_NAME = "Le nom ne peut pas être vide."
        const val IMPORT_LIST_GONE = "la liste choisie n’existe plus"
    }
}

/** Ligne fusionnée par un import : avant (pour l'annulation) et après. */
data class MergedItem(val before: ItemEntity, val after: ItemEntity)

/** Écritures d'un import, gardées pour pouvoir l'annuler ([MagoRepository.undoImport]). */
data class ImportBatch(
    val listId: String,
    /** Non null si la liste cible a été créée par cet import (l'annulation la supprime). */
    val createdList: ListEntity?,
    val merged: List<MergedItem>,
    val added: List<ItemEntity>
)
