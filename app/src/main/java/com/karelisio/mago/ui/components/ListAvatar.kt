package com.karelisio.mago.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.MagoSprings
import com.karelisio.mago.ui.theme.ToneColors
import com.karelisio.mago.ui.theme.stableHash

/** Nombre de formes proposées aux avatars de liste (voir [avatarPolygon]). */
const val AVATAR_SHAPE_COUNT = 10

/** Forme (0 until [count]) d'une liste, stable : dérivée de son id, pas de sa position. */
fun avatarShapeIndex(listId: String, count: Int = AVATAR_SHAPE_COUNT): Int =
    (stableHash(listId) % count).toInt()

/** Forme vers laquelle morphe l'avatar [index] quand on appuie (toujours différente). */
fun avatarPressedShapeIndex(index: Int, count: Int = AVATAR_SHAPE_COUNT): Int = (index + 3) % count

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun avatarPolygon(index: Int): RoundedPolygon = when (index) {
    0 -> MaterialShapes.Cookie9Sided
    1 -> MaterialShapes.Clover4Leaf
    2 -> MaterialShapes.Pill
    3 -> MaterialShapes.Sunny
    4 -> MaterialShapes.Cookie6Sided
    5 -> MaterialShapes.SoftBurst
    6 -> MaterialShapes.Flower
    7 -> MaterialShapes.Gem
    8 -> MaterialShapes.Puffy
    else -> MaterialShapes.Clover8Leaf
}

/** Initiale affichée dans l'avatar (première lettre ou chiffre du nom). */
fun avatarInitial(name: String): String =
    name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"

/**
 * Avatar d'une liste : forme Material expressive stable, couleur du ton de
 * son type, initiale. Avec [interactionSource] (celui de la carte), la forme
 * morphe vers une autre à l'appui et revient avec un ressort en relâchant
 * (pas de morphing si les animations sont désactivées).
 */
@Composable
fun ListAvatar(
    listId: String,
    name: String,
    tone: ToneColors,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    interactionSource: InteractionSource? = null
) {
    val shapeIndex = avatarShapeIndex(listId)
    val morph = remember(shapeIndex) {
        Morph(avatarPolygon(shapeIndex), avatarPolygon(avatarPressedShapeIndex(shapeIndex)))
    }
    val progress = remember { Animatable(0f) }
    if (interactionSource != null && LocalAnimationsEnabled.current) {
        val pressed by interactionSource.collectIsPressedAsState()
        LaunchedEffect(pressed) { progress.animateTo(if (pressed) 1f else 0f, MagoSprings.press) }
    }
    val color = tone.container
    Box(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val path = Path()
                val matrix = Matrix()
                onDrawBehind { drawMorph(morph, progress.asState(), path, matrix, color) }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = avatarInitial(name),
            style = if (size >= 44.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
            color = tone.content
        )
    }
}

/**
 * Dessine [morph] à la progression lue au dessin (aucune recomposition),
 * mis à l'échelle et centré dans la zone ; léger quart de tour en cours de
 * morphing pour un mouvement plus vivant.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMorph(
    morph: Morph,
    progress: State<Float>,
    path: Path,
    matrix: Matrix,
    color: androidx.compose.ui.graphics.Color,
    rotation: Float = 0f
) {
    val p = progress.value
    path.rewind()
    morph.toPath(p, path)
    matrix.reset()
    matrix.scale(size.width, size.height)
    path.transform(matrix)
    val bounds = path.getBounds()
    path.translate(Offset(size.width / 2f, size.height / 2f) - bounds.center)
    rotate(rotation + p * 30f) { drawPath(path, color) }
}
