package com.karelisio.mago.data

import android.content.Context
import com.karelisio.mago.BuildConfig
import com.karelisio.mago.data.api.ApiClient
import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.legacy.CapacitorMigration
import com.karelisio.mago.data.prefs.PrefsStore
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.data.repo.MagoRepository
import com.karelisio.mago.data.sync.NetworkMonitor
import com.karelisio.mago.data.sync.SyncManager
import com.karelisio.mago.data.sync.SyncQueue
import com.karelisio.mago.data.sync.SyncScheduler
import com.karelisio.mago.data.sync.SyncTriggers
import com.karelisio.mago.importer.ImportApplier
import com.karelisio.mago.importer.ImportCoordinator
import com.karelisio.mago.push.PushTokenManager
import com.karelisio.mago.push.fetchFcmToken
import com.karelisio.mago.push.isFirebaseReady
import com.karelisio.mago.update.ApkDownloader
import com.karelisio.mago.update.ApkInstaller
import com.karelisio.mago.update.UpdateChecker
import com.karelisio.mago.update.UpdateManager
import com.karelisio.mago.widget.ListOpenRequests
import com.karelisio.mago.widget.WidgetData
import com.karelisio.mago.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
            // Quitter le foyer : préférences liées au foyer effacées aussi,
            // syncs planifiées annulées, jeton FCM à renvoyer au prochain appairage.
            store.addWipeListener { prefsStore.clearHouseholdPrefs() }
            store.addWipeListener { syncScheduler.cancelAll() }
            store.addWipeListener { pushTokens.clearSent() }
            store.addWipeListener { listOpenRequests.clear() }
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

    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }

    /** Syncs WorkManager : retour du réseau, push FCM. */
    val syncScheduler: SyncScheduler by lazy { SyncScheduler(appContext) }

    val syncManager: SyncManager by lazy {
        SyncManager(
            db = database,
            queue = syncQueue,
            api = apiClient,
            scope = appScope,
            sessionKey = { sessionStore.session.value?.token },
            online = networkMonitor.online,
            scheduleOnNetwork = { syncScheduler.scheduleOnNetwork() }
        )
    }

    val repository: MagoRepository by lazy {
        MagoRepository(
            db = database,
            queue = syncQueue,
            memberId = { sessionStore.session.value?.memberId },
            requestSync = syncManager::requestSyncAfterLocalChange
        )
    }

    /** Sync au lancement, au retour au premier plan, au retour du réseau et toutes les 60 s appli visible. */
    val syncTriggers: SyncTriggers by lazy {
        SyncTriggers(
            flush = { syncManager.flush() },
            sessionKey = sessionStore.session.map { it?.token },
            online = networkMonitor.online
        )
    }

    /** Jeton FCM → Worker (push "sync"). */
    val pushTokens: PushTokenManager by lazy {
        PushTokenManager(
            prefs = appContext.getSharedPreferences(PushTokenManager.PREFS_NAME, Context.MODE_PRIVATE),
            session = sessionStore.session,
            scope = appScope,
            firebaseReady = { isFirebaseReady(appContext) },
            fetchToken = { fetchFcmToken() },
            sendToken = { apiClient.putFcmToken(it) }
        )
    }

    /** État du widget écran d'accueil, lu dans Room. */
    val widgetData: WidgetData by lazy {
        WidgetData(
            paired = sessionStore.session.map { it != null },
            widgetListId = prefsStore.widgetListId,
            lists = repository.lists,
            items = repository::items
        )
    }

    /** Redessine le widget à chaque changement de [widgetData]. */
    val widgetUpdater: WidgetUpdater by lazy { WidgetUpdater(appContext, widgetData.state, appScope) }

    /** Liste à ouvrir demandée par le widget (tap sur son nom). */
    val listOpenRequests: ListOpenRequests by lazy { ListOpenRequests() }

    /** Deep links mago://import reçus (file d'attente, rejeux bloqués). */
    val importCoordinator: ImportCoordinator by lazy { ImportCoordinator(prefsStore) }

    val importApplier: ImportApplier by lazy { ImportApplier(repository, prefsStore) }

    val capacitorMigration: CapacitorMigration by lazy {
        CapacitorMigration(
            appContext, sessionStore, syncQueue, database,
            // Session reprise : jeton FCM toujours renvoyé une fois.
            onSessionRestored = { pushTokens.clearSent() }
        )
    }

    /** Mises à jour in-app (releases GitHub, PackageInstaller). */
    val updateManager: UpdateManager by lazy {
        val http = UpdateChecker.httpClient()
        UpdateManager(
            context = appContext,
            prefs = prefsStore,
            checker = UpdateChecker(BuildConfig.GITHUB_REPO, http),
            downloader = ApkDownloader(http, File(appContext.cacheDir, "updates")),
            installer = ApkInstaller(appContext),
            scope = appScope,
            currentVersion = BuildConfig.VERSION_NAME
        )
    }
}
