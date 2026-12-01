package com.karelisio.mago.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.MagoSprings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Progression du geste retour prédictif sur un écran plein écran (0 = au repos). */
@Stable
class PredictiveBackState internal constructor() {
    internal var progress by mutableFloatStateOf(0f)
    internal var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
}

/**
 * Retour (bouton ou geste) d'un écran plein écran posé au-dessus de la
 * navigation (import) : pendant le geste, l'écran rétrécit et glisse vers le
 * bord opposé (aperçu de ce qui est dessous) ; geste annulé : il revient avec
 * un ressort ; geste validé : [onBack]. À combiner avec [predictiveBack].
 */
@Composable
fun rememberPredictiveBack(enabled: Boolean = true, onBack: () -> Unit): PredictiveBackState {
    val state = remember { PredictiveBackState() }
    val animations = LocalAnimationsEnabled.current
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { event ->
                if (animations) {
                    state.swipeEdge = event.swipeEdge
                    state.progress = event.progress
                }
            }
            onBack()
            // Normalement l'écran disparaît ; s'il reste (retour refusé), il reprend sa taille.
            scope.launch {
                delay(RESET_AFTER_BACK_MS)
                springBack(state)
            }
        } catch (e: CancellationException) {
            // Geste annulé : retour élastique à la taille normale.
            scope.launch { springBack(state) }
            throw e
        }
    }
    return state
}

private const val RESET_AFTER_BACK_MS = 700L

private suspend fun springBack(state: PredictiveBackState) {
    if (state.progress == 0f) return
    Animatable(state.progress).animateTo(0f, MagoSprings.enter) { state.progress = value }
}

/** Applique l'aperçu du geste retour de [state] (échelle, décalage, coins arrondis). */
fun Modifier.predictiveBack(state: PredictiveBackState): Modifier = graphicsLayer {
    val p = state.progress
    if (p > 0f) {
        val scale = 1f - 0.1f * p
        scaleX = scale
        scaleY = scale
        val shift = 8.dp.toPx() * p
        translationX = if (state.swipeEdge == BackEventCompat.EDGE_LEFT) shift else -shift
        transformOrigin = TransformOrigin(if (state.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else 0f, 0.5f)
        shape = RoundedCornerShape(28.dp * p)
        clip = true
    }
}
