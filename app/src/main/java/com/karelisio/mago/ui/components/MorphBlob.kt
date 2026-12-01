package com.karelisio.mago.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/**
 * Forme Material Expressive qui passe lentement de [start] à [end] (et
 * retour) en tournant doucement, avec [content] centré par-dessus. Statique
 * (forme [start], sans rotation) si [animate] est faux (« Supprimer les
 * animations »).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphBlob(
    start: RoundedPolygon,
    end: RoundedPolygon,
    color: Color,
    animate: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val morph = remember(start, end) { Morph(start, end) }
    val progress: State<Float>
    val rotation: State<Float>
    if (animate) {
        val transition = rememberInfiniteTransition(label = "blob")
        progress = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(MORPH_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "morph"
        )
        rotation = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(ROTATION_MS, easing = LinearEasing)),
            label = "rotation"
        )
    } else {
        progress = remember { StaticFloat }
        rotation = remember { StaticFloat }
    }
    Box(
        modifier = modifier.drawWithCache {
            val path = Path()
            val matrix = Matrix()
            onDrawBehind {
                // Lu au dessin seulement : l'animation ne recompose pas.
                morph.toPath(progress.value, path)
                matrix.reset()
                matrix.scale(size.width, size.height)
                path.transform(matrix)
                val bounds = path.getBounds()
                path.translate(Offset(size.width / 2f, size.height / 2f) - bounds.center)
                rotate(rotation.value) { drawPath(path, color) }
            }
        },
        contentAlignment = Alignment.Center,
        content = content
    )
}

private val StaticFloat: State<Float> = object : State<Float> {
    override val value: Float = 0f
}

private const val MORPH_MS = 3_200
private const val ROTATION_MS = 24_000
