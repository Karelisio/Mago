package com.karelisio.mago.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Portée des éléments partagés (SharedTransitionLayout autour du NavHost). */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Portée d'animation de la destination courante (fournie par chaque `composable<…>`). */
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Clé de l'élément partagé carte de liste → écran de la liste. */
fun listSharedKey(listId: String): String = "list-card-$listId"

/** Clé de l'avatar partagé d'une liste. */
fun listAvatarKey(listId: String): String = "list-avatar-$listId"

/** Clé du nom partagé d'une liste. */
fun listNameKey(listId: String): String = "list-name-$listId"

/** Rayon des coins d'une carte de liste (repris par le conteneur pendant la transition). */
val ListCardCorner = 28.dp

/**
 * Ressort des éléments partagés : amorti sans rebond pour le conteneur (un
 * écran entier qui rebondit fatigue l'œil), assez souple pour suivre le geste
 * retour prédictif sans à-coup.
 */
private val ListBoundsTransform = BoundsTransform { _, _ ->
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Rect.VisibilityThreshold
    )
}

/** Avatar et nom : léger rebond à l'arrivée. */
private val ElementBoundsTransform = BoundsTransform { _, _ ->
    spring(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Rect.VisibilityThreshold
    )
}

/** Coins arrondis lus au dessin (pas de recomposition par image). */
private class AnimatedCornerShape(private val radius: State<Dp>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        RoundedCornerShape(radius.value).createOutline(size, layoutDirection, density)
}

/**
 * Modifier « container transform » de la carte d'une liste ([isScreen] faux)
 * vers le fond de son écran ([isScreen] vrai), même clé des deux côtés. Côté
 * écran, les coins passent de ceux de la carte à 0 au rythme de la transition
 * (geste retour compris) : pas de saut de forme à l'arrivée ni au départ.
 * Sans portée (aperçu, test) : neutre.
 */
@Composable
fun Modifier.sharedListBounds(listId: String, isScreen: Boolean = false): Modifier {
    val transitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    val clipShape: Shape = if (isScreen) {
        val radius = animatedScope.transition.animateDp(label = "listCorner") { state ->
            if (state == EnterExitState.Visible) 0.dp else ListCardCorner
        }
        remember(radius) { AnimatedCornerShape(radius) }
    } else {
        RoundedCornerShape(ListCardCorner)
    }
    return with(transitionScope) {
        this@sharedListBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(listSharedKey(listId)),
            animatedVisibilityScope = animatedScope,
            boundsTransform = ListBoundsTransform,
            resizeMode = RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(clipShape)
        )
    }
}

/**
 * Avatar partagé carte ↔ barre du haut de la liste : tailles différentes,
 * donc mis à l'échelle (pas remesuré) pendant le trajet, au-dessus du conteneur.
 */
@Composable
fun Modifier.sharedListAvatar(listId: String): Modifier {
    val transitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    return with(transitionScope) {
        this@sharedListAvatar.sharedBounds(
            sharedContentState = rememberSharedContentState(listAvatarKey(listId)),
            animatedVisibilityScope = animatedScope,
            boundsTransform = ElementBoundsTransform,
            resizeMode = scaleToBounds(ContentScale.Fit, Alignment.Center),
            zIndexInOverlay = 1f
        )
    }
}

/**
 * Nom partagé carte ↔ barre du haut (même style de texte des deux côtés :
 * il glisse sans changer de taille), au-dessus du conteneur.
 */
@Composable
fun Modifier.sharedListName(listId: String): Modifier {
    val transitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    return with(transitionScope) {
        this@sharedListName.sharedElement(
            sharedContentState = rememberSharedContentState(listNameKey(listId)),
            animatedVisibilityScope = animatedScope,
            boundsTransform = ElementBoundsTransform,
            zIndexInOverlay = 1f
        )
    }
}
