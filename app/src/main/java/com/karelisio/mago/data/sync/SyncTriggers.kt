package com.karelisio.mago.data.sync

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Déclencheurs simples de la sync, tant que l'appli est visible (processus
 * STARTED) et appairée : un passage au lancement / retour au premier plan /
 * appairage, puis toutes les [periodMs] (filet si un push se perd).
 */
class SyncTriggers(
    private val flush: suspend () -> Unit,
    private val sessionKey: Flow<String?>,
    private val periodMs: Long = PERIOD_MS
) {
    fun start(owner: LifecycleOwner) {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                sessionKey.distinctUntilChanged().collectLatest { key ->
                    if (key == null) return@collectLatest
                    while (true) {
                        flush()
                        delay(periodMs)
                    }
                }
            }
        }
    }

    companion object {
        const val PERIOD_MS = 60_000L
    }
}
