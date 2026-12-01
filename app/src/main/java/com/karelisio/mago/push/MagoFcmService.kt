package com.karelisio.mago.push

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.karelisio.mago.MagoApp

/**
 * Seul service FCM de l'appli. Push data-only du Worker (`priority: high`) :
 * réveil silencieux, aucune notification affichée.
 */
class MagoFcmService : FirebaseMessagingService() {
    private val container get() = (application as MagoApp).container

    override fun onMessageReceived(message: RemoteMessage) {
        try {
            if (PushPolicy.isSyncRequest(message.data)) container.syncScheduler.syncNowExpedited()
        } catch (e: Exception) {
            // Le service tourne dans le processus de l'appli : ne jamais la faire planter.
            Log.w(TAG, "Push non traité", e)
        }
    }

    override fun onNewToken(token: String) {
        try {
            container.pushTokens.onNewToken(token)
        } catch (e: Exception) {
            Log.w(TAG, "Nouveau jeton FCM non traité", e)
        }
    }

    private companion object {
        const val TAG = "MagoPush"
    }
}
