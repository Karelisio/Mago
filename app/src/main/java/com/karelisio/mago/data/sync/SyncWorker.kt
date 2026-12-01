package com.karelisio.mago.data.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.karelisio.mago.MagoApp
import com.karelisio.mago.R

/**
 * Sync en arrière-plan (WorkManager), app ouverte ou fermée : retour du réseau
 * après une modification hors ligne ("sync-network") ou push FCM
 * ("sync-push", expedited). Voir [SyncScheduler].
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MagoApp).container
        if (container.sessionStore.session.value == null) return Result.success()
        val sync = container.syncManager
        sync.flush()
        val decision = SyncWorkPolicy.afterFlush(
            hasSession = container.sessionStore.session.value != null,
            pendingCount = sync.queue.count(),
            unreachable = sync.unreachable.value
        )
        return when (decision) {
            SyncWorkResult.RETRY -> Result.retry()
            SyncWorkResult.SUCCESS -> Result.success()
        }
    }

    /**
     * Exigé par le travail expedited sous Android 12 (API < 31), où WorkManager
     * le lance en service de premier plan. Canal discret ; sans
     * POST_NOTIFICATIONS (retirée), la notification n'est simplement pas
     * affichée. Jamais appelé à partir d'Android 12 (job expedited natif).
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.sync_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = context.getString(R.string.sync_channel_description)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.sync_notification_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private companion object {
        const val CHANNEL_ID = "sync"
        const val NOTIFICATION_ID = 4201
    }
}
