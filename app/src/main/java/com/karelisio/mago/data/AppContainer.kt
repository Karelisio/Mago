package com.karelisio.mago.data

import android.content.Context
import com.karelisio.mago.BuildConfig
import com.karelisio.mago.data.api.ApiClient
import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.legacy.CapacitorMigration
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.data.repo.MagoRepository
import com.karelisio.mago.data.sync.SyncManager
import com.karelisio.mago.data.sync.SyncQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * DI manuelle : dépendances de l'app, créées à la demande. Accès :
 * `(context.applicationContext as MagoApp).container`.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Scope applicatif (syncs en arrière-plan, nettoyages) : vit autant que le processus. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: MagoDatabase by lazy { MagoDatabase.build(appContext) }

    val sessionStore: SessionStore by lazy {
        SessionStore(
            prefs = appContext.getSharedPreferences(SessionStore.PREFS_NAME, Context.MODE_PRIVATE),
            api = { apiClient },
            flushSync = { syncManager.flush() },
            wipeData = { withContext(Dispatchers.IO) { database.clearAllTables() } }
        )
    }

    val apiClient: ApiClient by lazy {
        ApiClient(
            baseUrl = BuildConfig.API_URL,
            tokenProvider = { sessionStore.session.value?.token },
            // Jeton refusé (appareil retiré du foyer) : retour à l'appairage.
            onUnauthorized = { appScope.launch { sessionStore.wipeLocal() } }
        )
    }

    val syncQueue: SyncQueue by lazy { SyncQueue(database.queueDao(), database.transactionRunner) }

    val syncManager: SyncManager by lazy {
        SyncManager(
            db = database,
            queue = syncQueue,
            api = apiClient,
            scope = appScope,
            sessionKey = { sessionStore.session.value?.token }
        )
    }

    val repository: MagoRepository by lazy {
        MagoRepository(
            db = database,
            queue = syncQueue,
            memberId = { sessionStore.session.value?.memberId },
            requestSync = syncManager::requestSync
        )
    }

    val capacitorMigration: CapacitorMigration by lazy {
        CapacitorMigration(appContext, sessionStore, syncQueue, database)
    }
}
