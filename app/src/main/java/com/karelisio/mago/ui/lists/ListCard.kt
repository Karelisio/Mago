@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.lists

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.ui.components.AnimatedCounter
import com.karelisio.mago.ui.components.ListAvatar
import com.karelisio.mago.ui.navigation.ListCardCorner
import com.karelisio.mago.ui.navigation.sharedListAvatar
import com.karelisio.mago.ui.navigation.sharedListName
import com.karelisio.mago.ui.plural
import com.karelisio.mago.ui.theme.toneColors

/** « 3 articles à acheter », « Rien à acheter ». */
fun remainingLabel(remaining: Int): String =
    if (remaining == 0) "Rien à acheter" else "$remaining " + remainingSuffix(remaining)

/** Ce qui suit le nombre dans [remainingLabel] : « article à acheter », « articles à acheter ». */
fun remainingSuffix(remaining: Int): String =
    plural(remaining, "article").substringAfter(' ') + " à acheter"

/**
 * Carte d'une liste (écran d'accueil). [modifier] porte la poignée de
 * glisser-déposer et l'élément partagé ; [onDelete] null = pas propriétaire.
 */
@Composable
fun ListCard(
    list: ListEntity,
    remaining: Int,
    isDragging: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)?,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tone = toneColors(list.type)
    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "elevation")
    val container by animateColorAsState(
        if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainer,
        label = "container"
    )
    var menuOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                customActions = listOfNotNull(
                    onMoveUp?.let { CustomAccessibilityAction("Monter") { it(); true } },
                    onMoveDown?.let { CustomAccessibilityAction("Descendre") { it(); true } }
                )
            },
        shape = RoundedCornerShape(ListCardCorner),
        color = container,
        shadowElevation = elevation
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 88.dp)
                .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ListAvatar(
                listId = list.id,
                name = list.name,
                tone = tone,
                interactionSource = interactionSource,
                modifier = Modifier.sharedListAvatar(list.id)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = list.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .sharedListName(list.id)
                    )
                    if (list.isPrivate) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Liste privée",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                RemainingCounter(remaining)
            }
            Box {
                IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Actions pour ${list.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Renommer") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Articles restants : le nombre glisse chiffre par chiffre (vers le haut s'il
 * augmente, vers le bas s'il baisse) ; « Rien à acheter » à zéro (fondu).
 */
@Composable
private fun RemainingCounter(remaining: Int) {
    val color by animateColorAsState(
        if (remaining == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        label = "remainingColor"
    )
    val style = MaterialTheme.typography.bodyMedium
    AnimatedContent(
        targetState = remaining == 0,
        transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
        label = "remaining",
        modifier = Modifier.semantics(mergeDescendants = true) {}
    ) { empty ->
        if (empty) {
            Text(remainingLabel(0), style = style, color = color)
        } else {
            Row {
                AnimatedCounter(remaining, style = style, color = color)
                Text(" " + remainingSuffix(remaining), style = style, color = color)
            }
        }
    }
}
