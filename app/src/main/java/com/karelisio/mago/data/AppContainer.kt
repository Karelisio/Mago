package com.karelisio.mago.data

import android.content.Context
import com.karelisio.mago.BuildConfig
import com.karelisio.mago.data.api.ApiClient
import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.legacy.CapacitorMigration
import com.karelisio.mago.data.prefs.PrefsStore
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.data.repo.MagoRepository
import com.karelisio.mago.data.sync.SyncManager
import com.karelisio.mago.data.sync.SyncQueue
import com.karelisio.mago.data.sync.SyncTriggers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map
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
        ).also { store ->
            // Quitter le foyer : préférences liées au foyer effacées aussi.
            store.addWipeListener { prefsStore.clearHouseholdPrefs() }
        }
    }

    /** Préférences de l'appareil (thème, derniers choix, liste du widget). */
    val prefsStore: PrefsStore by lazy {
        PrefsStore(appContext.getSharedPreferences(PrefsStore.PREFS_NAME, Context.MODE_PRIVATE))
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

    /** Sync au lancement, au retour au premier plan et toutes les 60 s appli visible. */
    val syncTriggers: SyncTriggers by lazy {
        SyncTriggers(
            flush = { syncManager.flush() },
            sessionKey = sessionStore.session.map { it?.token }
        )
    }

    val capacitorMigration: CapacitorMigration by lazy {
        CapacitorMigration(appContext, sessionStore, syncQueue, database)
    }
}
