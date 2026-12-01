package com.karelisio.mago.data.sync

import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.QueueEntryEntity
import com.karelisio.mago.data.model.RowKey
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.model.isoTimestamp
import com.karelisio.mago.data.model.rowId
import java.util.UUID
import kotlinx.serialization.json.JsonObject

/** Exécute un bloc dans une transaction (Room : `withTransaction`, réentrant). */
interface TransactionRunner {
    suspend fun <T> inTransaction(block: suspend () -> T): T
}

/** Clé brute d'une entrée de file (projection Room). */
data class QueueKey(val tableName: String, val rowId: String)

/** Stockage de la file (Room en vrai : `QueueDao`, mémoire dans les tests). */
interface QueueStorage {
    suspend fun find(tableName: String, rowId: String): QueueEntryEntity?
    suspend fun insert(entry: QueueEntryEntity): Long
    suspend fun update(entry: QueueEntryEntity)
    suspend fun deleteIfVersion(tableName: String, rowId: String, version: String): Int
    suspend fun first(limit: Int): List<QueueEntryEntity>
    suspend fun count(): Int
    suspend fun keys(): List<QueueKey>
    suspend fun clear()
}

/**
 * File de sync hors ligne ordonnée, même sémantique que `offlineQueue.ts` :
 * une nouvelle version d'une ligne déjà en file la remplace SUR PLACE (même
 * `seq`) — une liste créée hors ligne puis renommée doit rester devant ses
 * articles, sinon le Worker les refuse (« liste inconnue »).
 */
class SyncQueue(
    private val storage: QueueStorage,
    private val tx: TransactionRunner,
    private val newVersion: () -> String = { UUID.randomUUID().toString() },
    private val now: () -> String = { isoTimestamp() }
) {
    /** Met une ligne (complète, ou partielle si [patch]) en file ; renvoie l'entrée stockée. */
    suspend fun enqueue(table: SyncTable, row: JsonObject, patch: Boolean = false): QueueEntryEntity {
        val id = requireNotNull(row.rowId()) { "Ligne sans id" }
        val json = MagoJson.encodeToString(JsonObject.serializer(), row)
        return tx.inTransaction {
            val existing = storage.find(table.wire, id)
            val entry = QueueEntryEntity(
                seq = existing?.seq ?: 0,
                tableName = table.wire,
                rowId = id,
                rowJson = json,
                version = newVersion(),
                patch = patch,
                enqueuedAt = now()
            )
            if (existing != null) {
                storage.update(entry)
                entry
            } else {
                entry.copy(seq = storage.insert(entry))
            }
        }
    }

    /**
     * Retire l'entrée seulement si elle est toujours la version envoyée : une
     * version plus récente, mise en file pendant la requête, reste en attente.
     */
    suspend fun removeIfUnchanged(table: String, rowId: String, version: String): Boolean =
        storage.deleteIfVersion(table, rowId, version) > 0

    suspend fun first(limit: Int): List<QueueEntryEntity> = storage.first(limit)

    suspend fun count(): Int = storage.count()

    /** Lignes ayant encore une écriture locale en attente. */
    suspend fun pendingKeys(): Set<RowKey> =
        storage.keys().mapNotNullTo(HashSet()) { key ->
            SyncTable.fromWire(key.tableName)?.let { RowKey(it, key.rowId) }
        }

    suspend fun clear() = storage.clear()
}
