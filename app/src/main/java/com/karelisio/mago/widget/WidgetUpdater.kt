package com.karelisio.mago.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Redessine le widget à chaque changement de son état (modification locale,
 * sync appliquée, liste choisie dans Réglages, appairage, départ du foyer).
 * Démarré par `MagoApp.onCreate` : tourne donc aussi quand le processus est
 * réveillé en arrière-plan (push FCM, WorkManager, callback du widget).
 */
class WidgetUpdater(
    private val context: Context,
    private val states: Flow<WidgetState>,
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEBOUNCE_MS
) {
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            states
                .distinctUntilChanged()
                .debounce(debounceMs)
                .catch { Log.w(TAG, "Suivi du widget interrompu", it) }
                .collectLatest {
                    try {
                        MagoWidget().updateAll(context)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.w(TAG, "Mise à jour du widget impossible", e)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "MagoWidget"
        const val DEBOUNCE_MS = 300L
    }
}
