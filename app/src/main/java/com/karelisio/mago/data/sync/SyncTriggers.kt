package com.karelisio.mago.data.sync

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Déclencheurs simples de la sync, tant que l'appli est visible (processus
 * STARTED) et appairée : un passage au lancement / retour au premier plan /
 * appairage, au retour du réseau ([online] repassé à true), puis toutes les
 * [periodMs] (filet si un push se perd). Appli fermée : [SyncWorker].
 */
class SyncTriggers(
    private val flush: suspend () -> Unit,
    private val sessionKey: Flow<String?>,
    private val online: Flow<Boolean> = emptyFlow(),
    private val periodMs: Long = PERIOD_MS
) {
    fun start(owner: LifecycleOwner) {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Valeur courante ignorée : le passage du premier plan s'en charge.
                // flush() sans session ne fait rien.
                launch {
                    online.distinctUntilChanged().drop(1).filter { it }.collect { flush() }
                }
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
