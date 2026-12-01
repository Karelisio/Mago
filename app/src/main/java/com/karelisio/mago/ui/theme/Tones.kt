package com.karelisio.mago.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Couleur stable d'un type de liste (ou d'une catégorie) créé à la volée par
// l'utilisateur : même nom → même ton, sur tous les téléphones et entre l'ancienne
// appli web et celle-ci (même hash que son `categoryTone.ts`, historique git).

/** Nombre de tons de la palette (ne pas changer : les couleurs de tous les types bougeraient). */
const val TONE_COUNT = 6

/** Hash 31 non signé sur 32 bits des unités UTF-16, identique à la version JS (`>>> 0`). */
fun stableHash(text: String): Long {
    var hash = 0L
    for (c in text) hash = (hash * 31 + c.code) and 0xFFFFFFFFL
    return hash
}

/** Ton (0 until [TONE_COUNT]) d'un nom de type ou de catégorie. */
fun categoryTone(name: String): Int = (stableHash(name) % TONE_COUNT).toInt()

/** Teintes de base des 6 tons (degrés) : terracotta, olive, vert, sarcelle, indigo, prune. */
internal val ToneHues = floatArrayOf(22f, 75f, 140f, 190f, 245f, 310f)

/**
 * Rapproche une teinte de celle du thème (couleurs dynamiques comprises) :
 * décalage de la moitié de l'écart, plafonné à [maxShift] degrés, par le plus court chemin.
 */
fun harmonizeHue(hue: Float, targetHue: Float, maxShift: Float = 15f): Float {
    val diff = ((targetHue - hue + 540f) % 360f) - 180f
    val shift = (diff / 2f).coerceIn(-maxShift, maxShift)
    return (hue + shift + 360f) % 360f
}

/** Teinte (degrés) d'une couleur RVB (composantes 0..1) ; 0 pour un gris. */
fun hueOf(red: Float, green: Float, blue: Float): Float {
    val maxC = max(red, max(green, blue))
    val minC = min(red, min(green, blue))
    val delta = maxC - minC
    if (delta < 1e-6f) return 0f
    val hue = when (maxC) {
        red -> 60f * (((green - blue) / delta) % 6f)
        green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return (hue + 360f) % 360f
}

/** Couleurs d'un ton : fond de pastille et contenu lisible dessus. */
@Immutable
data class ToneColors(val container: Color, val content: Color)

/**
 * Couleurs du ton d'un type de liste, harmonisées au thème courant ; le type
 * vide (« Sans type ») prend la couleur neutre secondaire du thème.
 */
@Composable
fun toneColors(type: String): ToneColors {
    val scheme = MaterialTheme.colorScheme
    if (type.isEmpty()) return ToneColors(scheme.secondaryContainer, scheme.onSecondaryContainer)
    val primary = scheme.primary
    val dark = scheme.surface.luminance() < 0.5f
    return remember(type, primary, dark) {
        val primaryHue = hueOf(primary.red, primary.green, primary.blue)
        val hue = harmonizeHue(ToneHues[categoryTone(type)], primaryHue)
        if (dark) {
            ToneColors(Color.hsl(hue, 0.32f, 0.30f), Color.hsl(hue, 0.70f, 0.86f))
        } else {
            ToneColors(Color.hsl(hue, 0.62f, 0.86f), Color.hsl(hue, 0.65f, 0.22f))
        }
    }
}

/** Écart angulaire (0..180) entre deux teintes — utilitaire de test. */
internal fun hueDistance(a: Float, b: Float): Float {
    val d = abs(a - b) % 360f
    return if (d > 180f) 360f - d else d
}
