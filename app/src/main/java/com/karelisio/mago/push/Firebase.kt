package com.karelisio.mago.push

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Firebase initialisé automatiquement (FirebaseInitProvider) seulement si
 * `google-services.json` était présent au build ; sinon aucun appel Firebase.
 */
fun isFirebaseReady(context: Context): Boolean =
    runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

suspend fun fetchFcmToken(): String? = FirebaseMessaging.getInstance().token.await()

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        when {
            task.isCanceled -> cont.cancel(CancellationException("Tâche Firebase annulée"))
            task.isSuccessful -> cont.resume(task.result)
            else -> cont.resumeWithException(task.exception ?: IllegalStateException("Tâche Firebase échouée"))
        }
    }
}
