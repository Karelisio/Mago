package com.karelisio.mago.data

import com.karelisio.mago.data.sync.SyncWorkPolicy
import com.karelisio.mago.data.sync.SyncWorkResult
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncWorkPolicyTest {
    @Test
    fun retriesWhenUnreachableWithPendingWrites() {
        assertEquals(SyncWorkResult.RETRY, SyncWorkPolicy.afterFlush(hasSession = true, pendingCount = 3, unreachable = true))
    }

    @Test
    fun successWhenQueueEmptyEvenIfUnreachable() {
        assertEquals(SyncWorkResult.SUCCESS, SyncWorkPolicy.afterFlush(hasSession = true, pendingCount = 0, unreachable = true))
    }

    @Test
    fun successWhenServerAnswered() {
        // Refus serveur (file non vide mais Worker joint) : pas de boucle de nouveaux essais.
        assertEquals(SyncWorkResult.SUCCESS, SyncWorkPolicy.afterFlush(hasSession = true, pendingCount = 2, unreachable = false))
    }

    @Test
    fun successWithoutSession() {
        assertEquals(SyncWorkResult.SUCCESS, SyncWorkPolicy.afterFlush(hasSession = false, pendingCount = 5, unreachable = true))
    }
}
