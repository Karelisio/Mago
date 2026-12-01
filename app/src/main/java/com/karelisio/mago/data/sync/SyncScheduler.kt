package com.karelisio.mago.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Planifie [SyncWorker] (WorkManager, initialisation par défaut via App
 * Startup). Les deux travaux exigent un réseau connecté : une modification
 * faite hors ligne part dès son retour, même appli fermée.
 */
class SyncScheduler(context: Context) {
    private val appContext = context.applicationContext

    /** File en attente et Worker injoignable : un passage dès que le réseau revient (un seul à la fois). */
    fun scheduleOnNetwork() = enqueue(WORK_NETWORK, ExistingWorkPolicy.KEEP, expedited = false)

    /** Push FCM "sync" : passage immédiat (expedited, sinon normal si le quota est épuisé). */
    fun syncNowExpedited() = enqueue(WORK_PUSH, ExistingWorkPolicy.REPLACE, expedited = true)

    /** Quitter le foyer : plus rien à synchroniser. */
    fun cancelAll() {
        runCatching {
            val workManager = WorkManager.getInstance(appContext)
            workManager.cancelUniqueWork(WORK_NETWORK)
            workManager.cancelUniqueWork(WORK_PUSH)
        }.onFailure { Log.w(TAG, "Annulation de la sync planifiée impossible", it) }
    }

    private fun enqueue(name: String, policy: ExistingWorkPolicy, expedited: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .apply { if (expedited) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        runCatching { WorkManager.getInstance(appContext).enqueueUniqueWork(name, policy, request) }
            .onFailure { Log.w(TAG, "Planification de la sync ($name) impossible", it) }
    }

    companion object {
        const val WORK_NETWORK = "sync-network"
        const val WORK_PUSH = "sync-push"
        private const val BACKOFF_SECONDS = 30L
        private const val TAG = "MagoSync"
    }
}
