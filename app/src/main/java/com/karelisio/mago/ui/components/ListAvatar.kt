package com.karelisio.mago.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.karelisio.mago.ui.theme.ToneColors
import com.karelisio.mago.ui.theme.stableHash

/** Nombre de formes proposées aux avatars de liste (voir [avatarPolygon]). */
const val AVATAR_SHAPE_COUNT = 10

/** Forme (0 until [count]) d'une liste, stable : dérivée de son id, pas de sa position. */
fun avatarShapeIndex(listId: String, count: Int = AVATAR_SHAPE_COUNT): Int =
    (stableHash(listId) % count).toInt()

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

/** Avatar d'une liste : forme Material expressive stable, couleur du ton de son type, initiale. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListAvatar(
    listId: String,
    name: String,
    tone: ToneColors,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp
) {
    val shape = avatarPolygon(avatarShapeIndex(listId)).toShape()
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tone.container),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = avatarInitial(name),
            style = MaterialTheme.typography.titleLarge,
            color = tone.content
        )
    }
}
