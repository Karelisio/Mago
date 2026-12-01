package com.karelisio.mago.data.db

import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.MetaEntry
import com.karelisio.mago.data.model.SyncErrorEntity
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.model.isoTimestamp
import com.karelisio.mago.data.sync.SyncStore
import com.karelisio.mago.data.sync.TransactionRunner
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject

/** [SyncStore] sur Room : lignes, curseur (table `meta`) et journal d'erreurs. */
class RoomSyncStore(private val db: MagoDatabase) : SyncStore, TransactionRunner by db.transactionRunner {

    override suspend fun cursor(): Long = db.metaDao().get(KEY_CURSOR)?.toLongOrNull() ?: 0L

    override suspend fun setCursor(cursor: Long) = db.metaDao().put(MetaEntry(KEY_CURSOR, cursor.toString()))

    override suspend fun upsertServerRows(table: SyncTable, rows: List<JsonObject>) {
        when (table) {
            SyncTable.LISTS -> db.listDao().upsert(decodeAll(rows, ListEntity.serializer()))
            SyncTable.ITEMS -> db.itemDao().upsert(decodeAll(rows, ItemEntity.serializer()))
            SyncTable.LIST_CATEGORIES ->
                db.categoryDao().upsertListCategories(decodeAll(rows, Category.serializer()))
            SyncTable.ITEM_CATEGORIES ->
                db.categoryDao().upsertItemCategories(decodeAll(rows, Category.serializer()))
        }
    }

    override suspend fun deleteRow(table: SyncTable, id: String) {
        when (table) {
            SyncTable.LISTS -> db.listDao().delete(id)
            SyncTable.ITEMS -> db.itemDao().delete(id)
            SyncTable.LIST_CATEGORIES -> db.categoryDao().deleteListCategory(id)
            SyncTable.ITEM_CATEGORIES -> db.categoryDao().deleteItemCategory(id)
        }
    }

    override suspend fun logError(tableName: String, rowId: String, message: String) {
        db.syncErrorDao().insert(
            SyncErrorEntity(at = isoTimestamp(), tableName = tableName, rowId = rowId, message = message)
        )
        db.syncErrorDao().trim(MAX_ERRORS)
    }

    companion object {
        const val KEY_CURSOR = "sync_cursor"
        const val MAX_ERRORS = 20

        /** Lignes JSON → entités ; une ligne illisible (colonne manquante…) est ignorée. */
        fun <T> decodeAll(rows: List<JsonObject>, serializer: KSerializer<T>): List<T> =
            rows.mapNotNull { row -> runCatching { MagoJson.decodeFromJsonElement(serializer, row) }.getOrNull() }
    }
}
