package com.karelisio.mago.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Portée des éléments partagés (SharedTransitionLayout autour du NavHost). */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Portée d'animation de la destination courante (fournie par chaque `composable<…>`). */
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Clé de l'élément partagé carte de liste → écran de la liste. */
fun listSharedKey(listId: String): String = "list-card-$listId"

/**
 * Modifier « container transform » de la carte d'une liste vers le fond de
 * son écran (même clé des deux côtés). Sans portée (aperçu, test) : neutre.
 */
@Composable
fun Modifier.sharedListBounds(listId: String): Modifier {
    val transitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    return with(transitionScope) {
        this@sharedListBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(listSharedKey(listId)),
            animatedVisibilityScope = animatedScope,
            resizeMode = RemeasureToBounds
        )
    }
}
