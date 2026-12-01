package com.karelisio.mago.data.sync

import com.karelisio.mago.data.api.ApiException
import com.karelisio.mago.data.api.SyncApi
import com.karelisio.mago.data.api.SyncChange
import com.karelisio.mago.data.api.SyncRequest
import com.karelisio.mago.data.api.SyncResponse
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.QueueEntryEntity
import com.karelisio.mago.data.model.RowKey
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.model.rowId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Données locales touchées par une sync (Room en vrai, mémoire dans les tests). */
interface SyncStore : TransactionRunner {
    suspend fun cursor(): Long
    suspend fun setCursor(cursor: Long)

    /** Upsert de lignes reçues du serveur (JSON brut ; une ligne illisible est ignorée). */
    suspend fun upsertServerRows(table: SyncTable, rows: List<JsonObject>)

    /** Suppression physique (seulement : écriture refusée d'une ligne inconnue du serveur). */
    suspend fun deleteRow(table: SyncTable, id: String)

    suspend fun logError(tableName: String, rowId: String, message: String)
}

enum class SyncStatus { SYNCED, PENDING, OFFLINE }

/**
 * Moteur de sync, logique pure (aucune dépendance Android) — équivalent de
 * `SyncContext.runSync()` : envoie la file par lots de [MAX_BATCH] puis
 * applique la réponse (retraits de file, refus, lignes du serveur, curseur)
 * dans une seule transaction.
 *
 * @param sessionKey jeton de la session courante (null = pas appairé : rien
 *   n'est envoyé). Une réponse arrivée après un changement de session
 *   (quitter le foyer, 401) est ignorée, pour ne rien réécrire dans une base
 *   tout juste effacée.
 */
class SyncEngine(
    private val queue: SyncQueue,
    private val store: SyncStore,
    private val api: SyncApi,
    private val scope: CoroutineScope,
    private val sessionKey: () -> String?,
    private val logger: (String, Throwable?) -> Unit = { _, _ -> }
) {
    private val _unreachable = MutableStateFlow(false)

    /** Dernière requête au Worker impossible (réseau, serveur injoignable). */
    val unreachable: StateFlow<Boolean> = _unreachable.asStateFlow()

    private val lock = Any()
    private var running: Deferred<Unit>? = null
    private var syncAgain = false

    /**
     * Envoie la file puis récupère les changements du foyer. Un appel pendant
     * une sync en cours attend la même (qui refait alors un passage).
     */
    suspend fun flush() {
        val job = synchronized(lock) {
            running?.let {
                syncAgain = true
                return@synchronized it
            }
            if (sessionKey() == null) return
            // LAZY : `running` est posé avant que la boucle puisse se terminer.
            scope.async(start = CoroutineStart.LAZY) { runLoop() }.also { running = it }
        }
        job.start()
        job.await()
    }

    private suspend fun runLoop() {
        var released = false
        try {
            while (true) {
                synchronized(lock) { syncAgain = false }
                val outcome = try {
                    syncBatch()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger("Sync échouée : ${e.message}", e)
                    Outcome.STOP
                }
                // Décision et libération atomiques : un flush() arrivé entre-temps
                // relance un passage au lieu d'attendre une sync déjà finie.
                synchronized(lock) {
                    if (outcome == Outcome.STOP || (outcome == Outcome.DONE && !syncAgain)) {
                        running = null
                        released = true
                        return
                    }
                }
            }
        } finally {
            if (!released) synchronized(lock) { running = null }
        }
    }

    private enum class Outcome { DONE, MORE, STOP }

    private suspend fun syncBatch(): Outcome {
        val token = sessionKey() ?: return Outcome.STOP
        val batch = queue.first(MAX_BATCH)
        val total = queue.count()
        val since = store.cursor()

        val response = try {
            api.sync(SyncRequest(since, batch.map { it.toChange() }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isNetwork) {
                _unreachable.value = true
            } else {
                _unreachable.value = false
                logger("Sync échouée (${e.status}) : ${e.message}", e)
            }
            return Outcome.STOP
        }
        _unreachable.value = false

        val applied = store.inTransaction {
            if (sessionKey() != token) return@inTransaction false
            applyResponse(batch, response)
            true
        }
        if (!applied) return Outcome.STOP
        return if (total > batch.size) Outcome.MORE else Outcome.DONE
    }

    private suspend fun applyResponse(batch: List<QueueEntryEntity>, response: SyncResponse) {
        val conflictKeys = SyncTable.entries.flatMapTo(HashSet()) { table ->
            response.conflicts[table].mapNotNull { row -> row.rowId()?.let { RowKey(table, it) } }
        }
        // Toute entrée envoyée a reçu une réponse définitive (acceptée, plus
        // ancienne que le serveur, refusée) : elle quitte la file, sauf si une
        // version plus récente y a été mise pendant la requête.
        val dropLocal = mutableListOf<RowKey>()
        batch.forEachIndexed { i, entry ->
            queue.removeIfUnchanged(entry.tableName, entry.rowId, entry.version)
            val result = response.results.getOrNull(i)
            if (result == RESULT_REJECTED || result == RESULT_MISSING) {
                val reason = response.reasons.getOrNull(i)
                    ?: if (result == RESULT_MISSING) "ligne absente du serveur" else "refusée"
                store.logError(entry.tableName, entry.rowId, "Refusée par le serveur : $reason")
                // Ligne inconnue du serveur (ou invisible) : la copie locale disparaît aussi.
                val table = SyncTable.fromWire(entry.tableName)
                if (table != null) {
                    val key = RowKey(table, entry.rowId)
                    if (key !in conflictKeys) dropLocal += key
                }
            }
        }

        // Lignes du serveur, sauf celles qui ont encore une écriture locale en
        // file (la version locale, plus récente, partira au prochain envoi).
        val pending = queue.pendingKeys()
        for (table in SyncTable.entries) {
            val incoming = (response.rows[table] + response.conflicts[table]).filter { row ->
                val id = row.rowId()
                id != null && RowKey(table, id) !in pending
            }
            if (incoming.isNotEmpty()) store.upsertServerRows(table, incoming)
        }
        for (key in dropLocal) {
            if (key !in pending) store.deleteRow(key.table, key.id)
        }
        store.setCursor(response.cursor)
    }

    private fun QueueEntryEntity.toChange(): SyncChange {
        val row = runCatching { MagoJson.decodeFromString(JsonObject.serializer(), rowJson) }
            .getOrElse { JsonObject(mapOf("id" to JsonPrimitive(rowId))) }
        return SyncChange(table = tableName, row = row, patch = patch)
    }

    companion object {
        /** Lot maximal par requête (le Worker en accepte 200). */
        const val MAX_BATCH = 100
        private const val RESULT_REJECTED = "rejected"
        private const val RESULT_MISSING = "missing"

        fun status(unreachable: Boolean, pendingCount: Int): SyncStatus = when {
            unreachable -> SyncStatus.OFFLINE
            pendingCount > 0 -> SyncStatus.PENDING
            else -> SyncStatus.SYNCED
        }
    }
}
