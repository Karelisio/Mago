package com.karelisio.mago.data.sync

/** Issue d'un passage de [SyncWorker], logique pure (testée sans Android). */
enum class SyncWorkResult { SUCCESS, RETRY }

object SyncWorkPolicy {
    /**
     * Nouvel essai (backoff exponentiel) seulement si des écritures locales
     * attendent encore ET que le Worker n'a pas pu être joint. Un refus du
     * serveur (4xx/5xx) n'est pas réessayé ici : la file repartira au prochain
     * premier plan / push.
     */
    fun afterFlush(hasSession: Boolean, pendingCount: Int, unreachable: Boolean): SyncWorkResult =
        if (hasSession && pendingCount > 0 && unreachable) SyncWorkResult.RETRY else SyncWorkResult.SUCCESS
}
