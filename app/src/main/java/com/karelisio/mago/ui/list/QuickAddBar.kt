@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.ui.theme.MagoSprings

private const val CHIP_IN_MS = 220
private const val CHIP_OUT_MS = 90

/** Décalage d'apparition d'une puce de catégorie (cascade plafonnée). */
private fun chipDelay(index: Int): Int = 60 + 30 * index.coerceAtMost(8)

/**
 * Saisie rapide ancrée en bas (au-dessus du clavier). Quand un nom est
 * saisi, la quantité, l'unité et les catégories apparaissent. Entrée =
 * ajouter ; le champ se vide et garde le focus. La catégorie n'est jamais
 * obligatoire.
 */
@Composable
fun QuickAddBar(
    name: String,
    onNameChange: (String) -> Unit,
    qty: String,
    onQtyChange: (String) -> Unit,
    qtyError: Boolean,
    unit: String,
    onUnitChange: (String) -> Unit,
    categories: List<Category>,
    selectedCategory: String?,
    onCategoryToggle: (String) -> Unit,
    onAdd: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val canAdd = name.isNotBlank() && !qtyError
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = name.isNotBlank(),
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
            ) {
                val panel = this
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = qty,
                            onValueChange = onQtyChange,
                            label = { Text("Qté") },
                            isError = qtyError,
                            supportingText = if (qtyError) ({ Text("Ex. 2 ou 1,5") }) else null,
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                            modifier = Modifier.width(112.dp)
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = onUnitChange,
                            label = { Text("Unité") },
                            placeholder = { Text("kg, l, boîtes…") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (canAdd) {
                                    onAdd()
                                    focusRequester.requestFocus()
                                }
                            }),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (categories.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(categories, key = { _, category -> category.id }) { index, category ->
                                val selected = category.name == selectedCategory
                                FilterChip(
                                    // Les puces arrivent en cascade quand le panneau s'ouvre.
                                    modifier = with(panel) {
                                        Modifier.animateEnterExit(
                                            enter = fadeIn(tween(CHIP_IN_MS, delayMillis = chipDelay(index))) +
                                                scaleIn(tween(CHIP_IN_MS, delayMillis = chipDelay(index)), initialScale = 0.8f),
                                            exit = fadeOut(tween(CHIP_OUT_MS))
                                        )
                                    },
                                    selected = selected,
                                    onClick = { onCategoryToggle(category.name) },
                                    label = { Text(category.name) },
                                    leadingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = name,
                    onValueChange = onNameChange,
                    placeholder = { Text("Ajouter un article") },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(onSend = { if (canAdd) onAdd() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                )
                val addScale by animateFloatAsState(
                    targetValue = if (canAdd) 1f else 0.88f,
                    animationSpec = MagoSprings.press,
                    label = "addScale"
                )
                FilledIconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = {
                        onAdd()
                        focusRequester.requestFocus()
                    },
                    enabled = canAdd,
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            scaleX = addScale
                            scaleY = addScale
                        }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Ajouter l’article")
                }
            }
        }
    }
}
