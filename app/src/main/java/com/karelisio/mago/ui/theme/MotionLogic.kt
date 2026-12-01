package com.karelisio.mago.ui.theme

// Logique pure des animations (testée sur JVM) : rien ici ne dépend de Compose.

/** Écart entre deux éléments d'une apparition en cascade. */
const val CASCADE_STEP_MS = 35L

/** Au-delà de ce rang, les éléments apparaissent en même temps que le dernier échelonné. */
const val CASCADE_MAX_STEPS = 12

/** Durée (approchée) de l'apparition d'un élément de la cascade. */
const val CASCADE_ITEM_MS = 420L

/**
 * Délai d'apparition de l'élément de rang [index] (0 = premier) dans une
 * cascade : [step] ms par rang, plafonné à [maxSteps] rangs pour qu'une
 * longue liste ne fasse pas attendre ses derniers éléments.
 */
fun cascadeDelayMillis(index: Int, step: Long = CASCADE_STEP_MS, maxSteps: Int = CASCADE_MAX_STEPS): Long =
    index.coerceIn(0, maxSteps) * step

/**
 * Durée pendant laquelle un élément qui se compose pour la première fois
 * joue encore la cascade : passé ce délai (défilement, retour sur l'écran),
 * il apparaît directement.
 */
fun cascadeWindowMillis(step: Long = CASCADE_STEP_MS, maxSteps: Int = CASCADE_MAX_STEPS): Long =
    cascadeDelayMillis(maxSteps, step, maxSteps) + CASCADE_ITEM_MS

/** Sens d'un compteur animé : +1 s'il augmente, -1 s'il baisse, 0 s'il ne change pas. */
fun countDirection(old: Int, new: Int): Int = new.compareTo(old).coerceIn(-1, 1)

/**
 * Chiffres d'un compteur, indexés depuis la droite (0 = unités) : la clé
 * d'animation d'un chiffre reste stable quand le nombre gagne un chiffre
 * (9 → 10 : les unités restent les unités).
 */
fun digitsFromRight(count: Int): List<Pair<Int, Char>> {
    val text = count.toString()
    return text.mapIndexed { i, c -> (text.length - 1 - i) to c }
}
