package com.karelisio.mago.ui.list

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.ui.itemSubtitle
import com.karelisio.mago.ui.quantityLabel

/** Rayons (dp) des coins haut et bas d'une ligne selon sa place dans son groupe (liste « segmentée »). */
fun segmentCorners(index: Int, count: Int, outer: Int = 20, inner: Int = 4): Pair<Int, Int> {
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return top to bottom
}

/**
 * Ligne d'un article : case à cocher (haptique), nom, recette / note,
 * quantité. Coché : barré et atténué. Appui sur la ligne : édition.
 */
@Composable
fun ItemRow(
    item: ItemEntity,
    index: Int,
    count: Int,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val (top, bottom) = segmentCorners(index, count)
    val shape = RoundedCornerShape(topStart = top.dp, topEnd = top.dp, bottomStart = bottom.dp, bottomEnd = bottom.dp)
    val contentColor by animateColorAsState(
        if (item.completed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface,
        label = "itemColor"
    )
    val quantity = quantityLabel(item)
    val subtitle = itemSubtitle(item)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = if (item.completed) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onEdit)
                .heightIn(min = 56.dp)
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Checkbox(
                checked = item.completed,
                onCheckedChange = { checked ->
                    haptic.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onToggle()
                },
                modifier = Modifier.semantics { contentDescription = item.name }
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = contentColor,
                    textDecoration = if (item.completed) TextDecoration.LineThrough else null,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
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
                        color = if (item.completed) contentColor else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
