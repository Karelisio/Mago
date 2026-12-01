package com.karelisio.mago.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

// Transitions Material motion (durées des specs M3 : 300 ms, sortie au tiers).
// Le geste retour prédictif joue les transitions « pop » au rythme du doigt :
// elles restent donc des tweens (pas de délai bloquant) pour bien suivre le geste.

private const val DURATION_MS = 300
private const val OUT_MS = DURATION_MS * 35 / 100

/** Décalage de l'axe partagé (fraction de la largeur). */
private const val AXIS_SHIFT = 10

/** Fade through, entrée : fondu après la sortie + légère mise à l'échelle. */
fun fadeThroughIn(): EnterTransition =
    fadeIn(tween(DURATION_MS - OUT_MS, delayMillis = OUT_MS, easing = LinearOutSlowInEasing)) +
        scaleIn(tween(DURATION_MS - OUT_MS, delayMillis = OUT_MS, easing = LinearOutSlowInEasing), initialScale = 0.96f)

/** Fade through, sortie : fondu rapide. */
fun fadeThroughOut(): ExitTransition = fadeOut(tween(OUT_MS, easing = FastOutLinearInEasing))

/** Axe horizontal partagé, entrée ([forward] : vers un écran « plus profond »). */
fun sharedAxisXIn(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(DURATION_MS)) { width -> (if (forward) width else -width) / AXIS_SHIFT } +
        fadeIn(tween(DURATION_MS - OUT_MS, delayMillis = OUT_MS, easing = LinearOutSlowInEasing))

/** Axe horizontal partagé, sortie. */
fun sharedAxisXOut(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(DURATION_MS)) { width -> (if (forward) -width else width) / AXIS_SHIFT } +
        fadeOut(tween(OUT_MS, easing = FastOutLinearInEasing))
