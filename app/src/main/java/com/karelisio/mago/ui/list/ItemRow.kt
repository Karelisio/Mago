package com.karelisio.mago.ui.list

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.ui.components.AnimatedCheck
import com.karelisio.mago.ui.components.CHECK_DRAW_MS
import com.karelisio.mago.ui.itemSubtitle
import com.karelisio.mago.ui.quantityLabel
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.MagoSprings

/** Rayons (dp) des coins haut et bas d'une ligne selon sa place dans son groupe (liste « segmentée »). */
fun segmentCorners(index: Int, count: Int, outer: Int = 20, inner: Int = 4): Pair<Int, Int> {
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return top to bottom
}

/** Délai pendant lequel une ligne tout juste composée peut encore jouer son entrée. */
private const val LATE_ENTRANCE_NS = 150_000_000L

/** Durée du trait qui barre le nom (démarre juste après la coche). */
private const val STRIKE_MS = 300

/**
 * Ligne d'un article : coche animée (haptique), nom, recette / note,
 * quantité. Cocher trace la coche puis barre le nom de gauche à droite en
 * l'atténuant ; décocher fait l'inverse. Appui sur la ligne : édition.
 * [entrance] : article tout juste ajouté, qui « naît » depuis la saisie en
 * bas (fondu + montée + légère échelle). Coins animés quand la ligne change
 * de place dans son groupe.
 */
@Composable
fun ItemRow(
    item: ItemEntity,
    index: Int,
    count: Int,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    entrance: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val animations = LocalAnimationsEnabled.current
    val (top, bottom) = segmentCorners(index, count)
    val topRadius by animateDpAsState(top.dp, label = "topCorner")
    val bottomRadius by animateDpAsState(bottom.dp, label = "bottomCorner")
    val shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius, bottomStart = bottomRadius, bottomEnd = bottomRadius)
    val container by animateColorAsState(
        if (item.completed) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainer,
        label = "itemContainer"
    )
    val strike = animateFloatAsState(
        targetValue = if (item.completed) 1f else 0f,
        animationSpec = if (animations) {
            tween(STRIKE_MS, delayMillis = CHECK_DRAW_MS / 3, easing = FastOutSlowInEasing)
        } else {
            snap()
        },
        label = "strike"
    )
    val enter = remember(item.id) { Animatable(if (entrance && animations) 0f else 1f) }
    val composedAt = remember(item.id) { System.nanoTime() }
    LaunchedEffect(item.id, entrance) {
        // L'id de l'article ajouté peut arriver une image après la ligne (Room
        // émet avant la fin de l'ajout) : la ligne vient de naître, on rejoue l'entrée.
        if (entrance && animations && enter.value == 1f && System.nanoTime() - composedAt < LATE_ENTRANCE_NS) {
            enter.snapTo(0f)
        }
        if (enter.value < 1f) enter.animateTo(1f, MagoSprings.enter)
    }
    val quantity = quantityLabel(item)
    val subtitle = itemSubtitle(item)
    Surface(
        modifier = modifier
            .graphicsLayer {
                val p = enter.value
                if (p != 1f) {
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 72.dp.toPx()
                    val scale = 0.92f + 0.08f * p
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
            }
            .fillMaxWidth(),
        shape = shape,
        color = container
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onEdit)
                .heightIn(min = 56.dp)
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedCheck(
                checked = item.completed,
                onCheckedChange = { checked ->
                    haptic.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onToggle()
                },
                contentDescription = item.name
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                StrikeText(
                    text = item.name,
                    strike = strike,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = 1f - 0.3f * strike.value }
                    )
                }
            }
            if (quantity.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (item.completed) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = quantity,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (item.completed) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * Nom d'article barré progressivement : un trait par ligne de texte, tracé
 * de gauche à droite (de droite à gauche en RTL) ligne après ligne, pendant
 * que le texte s'atténue. [strike] (0..1) n'est lu qu'au dessin.
 */
@Composable
private fun StrikeText(text: String, strike: State<Float>, color: Color, lineColor: Color) {
    val style = MaterialTheme.typography.bodyLarge
    val layout = remember { arrayOfNulls<TextLayoutResult>(1) }
    val fontSize: TextUnit = style.fontSize
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout[0] = it },
        modifier = Modifier
            .graphicsLayer { alpha = 1f - 0.42f * strike.value }
            .drawWithContent {
                drawContent()
                val p = strike.value
                val result = layout[0] ?: return@drawWithContent
                if (p <= 0f) return@drawWithContent
                val lines = result.lineCount
                var total = 0f
                for (i in 0 until lines) total += result.getLineRight(i) - result.getLineLeft(i)
                var remaining = total * p
                val stroke = 1.6.dp.toPx()
                val rtl = layoutDirection == LayoutDirection.Rtl
                val lift = if (fontSize.isSp) fontSize.toPx() * 0.28f else 0f
                for (i in 0 until lines) {
                    if (remaining <= 0f) break
                    val left = result.getLineLeft(i)
                    val right = result.getLineRight(i)
                    val drawn = minOf(right - left, remaining)
                    remaining -= drawn
                    val y = result.getLineBaseline(i) - lift
                    val start = if (rtl) right else left
                    val end = if (rtl) right - drawn else left + drawn
                    drawLine(lineColor, Offset(start, y), Offset(end, y), strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
    )
}
