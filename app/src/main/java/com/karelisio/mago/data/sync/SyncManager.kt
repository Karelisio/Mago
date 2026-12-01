package com.karelisio.mago.data.sync

import android.util.Log
import com.karelisio.mago.data.api.SyncApi
import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.db.RoomSyncStore
import com.karelisio.mago.data.model.SyncErrorEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Sync de l'app : moteur ([SyncEngine]) branché sur Room et le Worker, statut
 * observable. Les déclencheurs (démarrage, premier plan, push, réseau,
 * minuterie) arrivent aux jalons suivants ; ici seulement [flush] /
 * [requestSync].
 */
class SyncManager(
    private val db: MagoDatabase,
    val queue: SyncQueue,
    api: SyncApi,
    private val scope: CoroutineScope,
    sessionKey: () -> String?
) {
    private val engine = SyncEngine(
        queue = queue,
        store = RoomSyncStore(db),
        api = api,
        scope = scope,
        sessionKey = sessionKey,
        logger = { message, error -> Log.w(TAG, message, error) }
    )

    /** Nombre d'écritures locales en attente d'envoi. */
    val pendingCount: StateFlow<Int> =
        db.queueDao().observeCount().stateIn(scope, SharingStarted.Eagerly, 0)

    /** OFFLINE si le dernier essai n'a pas joint le Worker, sinon PENDING si la file n'est pas vide, sinon SYNCED. */
    val status: StateFlow<SyncStatus> =
        combine(engine.unreachable, pendingCount, SyncEngine::status)
            .stateIn(scope, SharingStarted.Eagerly, SyncStatus.SYNCED)

    /** Journal des écritures refusées (20 dernières, plus récente d'abord). */
    val errors: Flow<List<SyncErrorEntity>> = db.syncErrorDao().observeAll()

    /** Envoie la file puis récupère les changements ; attend la sync en cours s'il y en a une. */
    suspend fun flush() = engine.flush()

    /** [flush] en arrière-plan, sur le scope applicatif. */
    fun requestSync() {
        scope.launch { flush() }
    }

    /** « Vider la file » (Réglages > Synchronisation, après confirmation). */
    suspend fun resetQueue() = queue.clear()

    suspend fun clearErrors() = db.syncErrorDao().clear()

    private companion object {
        const val TAG = "MagoSync"
    }
}
