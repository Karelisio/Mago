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
 * observable. Déclencheurs : [SyncTriggers] (appli visible), [SyncWorker]
 * (push FCM, retour du réseau appli fermée).
 *
 * @param online réseau par défaut présent ([NetworkMonitor]).
 * @param scheduleOnNetwork planifie une sync au retour du réseau
 *   ([SyncScheduler.scheduleOnNetwork]) : appelé quand un passage n'a pas joint
 *   le Worker avec une file non vide, et à chaque modification locale faite
 *   sans réseau.
 */
class SyncManager(
    private val db: MagoDatabase,
    val queue: SyncQueue,
    api: SyncApi,
    private val scope: CoroutineScope,
    private val sessionKey: () -> String?,
    private val online: StateFlow<Boolean>,
    private val scheduleOnNetwork: () -> Unit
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

    /** Dernier essai sans réponse du Worker (réseau). */
    val unreachable: StateFlow<Boolean> get() = engine.unreachable

    /**
     * OFFLINE si pas de réseau ou si le dernier essai n'a pas joint le Worker,
     * sinon PENDING si la file n'est pas vide, sinon SYNCED.
     */
    val status: StateFlow<SyncStatus> =
        combine(engine.unreachable, online, pendingCount) { unreachable, isOnline, pending ->
            SyncEngine.status(unreachable || !isOnline, pending)
        }.stateIn(scope, SharingStarted.Eagerly, SyncStatus.SYNCED)

    /** Journal des écritures refusées (20 dernières, plus récente d'abord). */
    val errors: Flow<List<SyncErrorEntity>> = db.syncErrorDao().observeAll()

    /**
     * Envoie la file puis récupère les changements ; attend la sync en cours
     * s'il y en a une. Worker injoignable avec une file non vide : sync
     * WorkManager planifiée au retour du réseau.
     */
    suspend fun flush() {
        engine.flush()
        if (sessionKey() != null && engine.unreachable.value && queue.count() > 0) scheduleOnNetwork()
    }

    /** [flush] en arrière-plan, sur le scope applicatif. */
    fun requestSync() {
        scope.launch { flush() }
    }

    /**
     * Après une modification locale : [requestSync], et sans réseau, sync
     * WorkManager planifiée tout de suite (part au retour du réseau même si
     * l'appli est fermée entre-temps).
     */
    fun requestSyncAfterLocalChange() {
        if (!online.value) scheduleOnNetwork()
        requestSync()
    }

    /** « Vider la file » (Réglages > Synchronisation, après confirmation). */
    suspend fun resetQueue() = queue.clear()

    suspend fun clearErrors() = db.syncErrorDao().clear()

    private companion object {
        const val TAG = "MagoSync"
    }
}
