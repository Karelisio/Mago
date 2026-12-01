package com.karelisio.mago.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.karelisio.mago.system.SystemSettings
import kotlinx.coroutines.delay

/**
 * Animations décoratives permises (faux si « Supprimer les animations » /
 * échelle d'animation à 0). Fourni par [MagoTheme] ; à faux : pas de
 * cascade, pas de délai avant un déplacement, pas de morphing, transitions
 * réduites à un fondu. Compose rend de toute façon ses animations
 * instantanées dans ce cas : ce drapeau couvre ce qu'il ne voit pas (délais
 * de coroutine, animations infinies, effets purement décoratifs).
 */
val LocalAnimationsEnabled = compositionLocalOf { true }

/** Lit le réglage système, relu à chaque retour dans l'appli (ON_RESUME). */
@Composable
internal fun rememberSystemAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(!SystemSettings.animationsDisabled(context)) }
    LifecycleResumeEffect(context) {
        enabled = !SystemSettings.animationsDisabled(context)
        onPauseOrDispose {}
    }
    return enabled
}

/** Ressorts communs (Material 3 Expressive : mouvements physiques, légèrement rebondis). */
object MagoSprings {
    /** Article qui rejoint (ou quitte) la section « Cochés ». */
    val checkPlacement: FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    /** Déplacements ordinaires dans une liste (réordonnancement, ajout voisin). */
    val placement: FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    /** Apparition (progression 0 → 1, rebond discret). */
    val enter: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)

    /** Retour élastique d'une forme pressée. */
    val press: FiniteAnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
}

/**
 * Apparition en cascade des éléments d'un écran, jouée une seule fois : à
 * la première composition du contenu (pas à chaque recomposition, ni au
 * défilement, ni au retour sur l'écran — l'état est sauvegardé avec lui).
 */
@Stable
class CascadeState internal constructor(
    private val played: MutableState<Boolean>,
    private val enabled: Boolean
) {
    /** Un élément qui se compose maintenant doit-il jouer la cascade ? */
    val isRunning: Boolean get() = enabled && !played.value

    internal fun finish() {
        played.value = true
    }
}

/**
 * [CascadeState] d'un écran. La fenêtre de cascade démarre quand [contentShown]
 * passe à vrai (contenu chargé, pas pendant l'indicateur de chargement).
 */
@Composable
fun rememberCascadeState(contentShown: Boolean): CascadeState {
    val enabled = LocalAnimationsEnabled.current
    val played = rememberSaveable { mutableStateOf(false) }
    val state = remember(played, enabled) { CascadeState(played, enabled) }
    LaunchedEffect(contentShown, played.value) {
        if (contentShown && !played.value) {
            delay(cascadeWindowMillis())
            state.finish()
        }
    }
    return state
}

/**
 * Fait apparaître l'élément de rang [index] (fondu + léger glissement vers le
 * haut) si la cascade de [state] est en cours à sa première composition.
 * Animation lue au dessin seulement (graphicsLayer) : aucune recomposition.
 */
@Composable
fun Modifier.cascadeEnter(state: CascadeState, index: Int): Modifier {
    val animate = remember { state.isRunning }
    if (!animate) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(cascadeDelayMillis(index))
        progress.animateTo(1f, MagoSprings.enter)
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 24.dp.toPx()
    }
}
