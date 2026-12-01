@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.importer.ImportArgs
import com.karelisio.mago.importer.ImportPayload
import com.karelisio.mago.importer.ImportTarget
import com.karelisio.mago.importer.PendingImport
import com.karelisio.mago.importer.PlannedEntry
import com.karelisio.mago.importer.formatQuantity
import com.karelisio.mago.importer.pickDefaultTarget
import com.karelisio.mago.importer.planImport
import com.karelisio.mago.ui.components.LocalAppSnackbarHostState
import com.karelisio.mago.ui.components.SwitchRow
import com.karelisio.mago.ui.components.predictiveBack
import com.karelisio.mago.ui.components.rememberPredictiveBack
import com.karelisio.mago.ui.lists.PRIVATE_LIST_HINT
import com.karelisio.mago.ui.plural
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

private const val NEW_LIST = "__new__"

private val IntSetSaver = Saver<Set<Int>, IntArray>(save = { it.toIntArray() }, restore = { it.toSet() })

/** « 3 articles à ajouter ». */
private fun articlesTitle(count: Int) = plural(count, "article") + " à ajouter"

/** « Import depuis Mijote · 2 autres en attente ». */
fun importSubtitle(source: String, queuedCount: Int): String =
    "Import depuis $source" + if (queuedCount > 0) " · $queuedCount autre${if (queuedCount > 1) "s" else ""} en attente" else ""

/** Aperçu « 3 ajouts · 1 fusion » (vide si rien n'est sélectionné). */
fun planSummary(plan: List<PlannedEntry>): String {
    val adds = plan.count { it is PlannedEntry.Add }
    val merges = plan.count { it is PlannedEntry.Merge }
    return listOfNotNull(
        plural(adds, "ajout").takeIf { adds > 0 },
        plural(merges, "fusion").takeIf { merges > 0 }
    ).joinToString(" · ").ifEmpty { "Aucun article sélectionné" }
}

/** Indication sous un article sélectionné (fusion avec la liste, regroupement dans l'import). */
fun planHint(entry: PlannedEntry?, index: Int): String? {
    if (entry == null) return null
    val isFirst = entry.sourceIndexes.firstOrNull() == index
    return when (entry) {
        is PlannedEntry.Merge -> {
            if (!isFirst) return "Regroupé ci-dessus"
            val unit = entry.existing.unit
            val before = formatQuantity(entry.existing.qty, unit).ifEmpty { "déjà présent" }
            val after = formatQuantity(entry.qty, unit)
            if (after.isNotEmpty()) "Déjà dans la liste : $before → $after" else "Déjà dans la liste"
        }
        is PlannedEntry.Add -> when {
            entry.sourceIndexes.size <= 1 -> null
            isFirst -> "Regroupé : " + formatQuantity(entry.qty, entry.unit).ifEmpty { "${entry.sourceIndexes.size}×" }
            else -> "Regroupé ci-dessus"
        }
    }
}

/** Attente des listes (8 s max) : rien à choisir encore, Annuler possible. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ImportLoadingScreen(pending: PendingImport, queuedCount: Int, onCancel: () -> Unit) {
    val back = rememberPredictiveBack(onBack = onCancel)
    Scaffold(
        modifier = Modifier.predictiveBack(back),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(articlesTitle(pending.payload.items.size)) },
                subtitle = { Text(importSubtitle(pending.payload.source, queuedCount)) },
                navigationIcon = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onCancel) { Icon(Icons.Rounded.Close, contentDescription = "Annuler l’import") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            LoadingIndicator(Modifier.size(56.dp))
            Text("Chargement des listes…", style = MaterialTheme.typography.bodyLarge)
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onCancel) { Text("Annuler") }
        }
    }
}

/**
 * Écran de confirmation d'un import (port de ImportSheet.tsx) : liste cible
 * (existante ou nouvelle), articles à cocher, fusion, aperçu.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ImportConfirmScreen(
    pending: PendingImport,
    queuedCount: Int,
    lists: List<ListEntity>,
    listTypes: List<Category>,
    itemCategories: List<Category>,
    lastImportListId: String?,
    lastListType: String?,
    itemsOf: (String) -> Flow<List<ItemEntity>>,
    onCancel: () -> Unit,
    onConfirm: (ImportArgs) -> Unit
) {
    val payload = pending.payload
    val back = rememberPredictiveBack(onBack = onCancel)

    // Cible calculée une fois à l'ouverture : elle ne change pas sous les
    // doigts si les listes se rafraîchissent.
    val initialTarget = remember(pending.id) {
        pickDefaultTarget(lists, payload.listName, lastImportListId, "Import ${payload.source}")
    }
    var targetValue by rememberSaveable(pending.id) {
        mutableStateOf((initialTarget as? ImportTarget.Existing)?.listId ?: NEW_LIST)
    }
    var newName by rememberSaveable(pending.id) {
        mutableStateOf((initialTarget as? ImportTarget.New)?.name ?: payload.listName ?: "Import ${payload.source}")
    }
    var newType by rememberSaveable(pending.id) { mutableStateOf(lastListType) }
    var newPrivate by rememberSaveable(pending.id) { mutableStateOf(false) }
    var merge by rememberSaveable(pending.id) { mutableStateOf(true) }
    var selected by rememberSaveable(pending.id, stateSaver = IntSetSaver) { mutableStateOf(payload.items.indices.toSet()) }

    // Liste choisie supprimée entre-temps : on bascule sur « Nouvelle liste ».
    val isNew = targetValue == NEW_LIST || lists.none { it.id == targetValue }
    val typeNames = listTypes.map { it.name }
    val effectiveType = newType?.takeIf { it in typeNames }

    val existingFlow = remember(isNew, targetValue) { if (isNew) flowOf(emptyList()) else itemsOf(targetValue) }
    val existing by existingFlow.collectAsStateWithLifecycle(emptyList())
    val knownCategories = remember(itemCategories) { itemCategories.map { it.name } }
    val selectedSorted = remember(selected) { selected.sorted() }
    val plan = remember(payload, selectedSorted, existing, isNew, merge, knownCategories) {
        planImport(payload.items, selectedSorted, if (isNew) emptyList() else existing, merge, knownCategories)
    }
    val entryByIndex = remember(plan) { plan.flatMap { entry -> entry.sourceIndexes.map { it to entry } }.toMap() }
    val canConfirm = selected.isNotEmpty() && (!isNew || newName.isNotBlank())

    fun confirm() {
        if (!canConfirm) return
        onConfirm(
            ImportArgs(
                payload = payload,
                target = if (isNew) ImportTarget.New(newName.trim()) else ImportTarget.Existing(targetValue),
                newListType = effectiveType.orEmpty(),
                newListPrivate = newPrivate,
                selected = selectedSorted,
                merge = merge,
                knownCategories = knownCategories
            )
        )
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier
            .predictiveBack(back)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(articlesTitle(payload.items.size)) },
                subtitle = { Text(importSubtitle(payload.source, queuedCount)) },
                navigationIcon = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onCancel) { Icon(Icons.Rounded.Close, contentDescription = "Annuler l’import") }
                },
                scrollBehavior = scrollBehavior
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        planSummary(plan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text("Annuler") }
                    Button(shapes = ButtonDefaults.shapes(), onClick = ::confirm, enabled = canConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Importer (${selected.size})")
                    }
                }
            }
        },
        snackbarHost = { LocalAppSnackbarHostState.current?.let { SnackbarHost(it) } }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "target") {
                TargetCard(
                    lists = lists,
                    listTypes = listTypes,
                    targetValue = if (isNew) NEW_LIST else targetValue,
                    onTargetChange = { targetValue = it },
                    newName = newName,
                    onNewNameChange = { newName = it },
                    selectedType = effectiveType,
                    onTypeChange = { newType = it },
                    newPrivate = newPrivate,
                    onPrivateChange = { newPrivate = it }
                )
            }
            item(key = "merge") {
                SwitchRow(
                    icon = Icons.AutoMirrored.Rounded.MergeType,
                    title = "Fusionner avec les articles identiques",
                    subtitle = "Même nom et même unité : les quantités s’additionnent (articles encore à acheter seulement).",
                    checked = merge,
                    onCheckedChange = { merge = it },
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            item(key = "select") {
                SelectBar(payload, selected, onSelectAll = { all ->
                    selected = if (all) payload.items.indices.toSet() else emptySet()
                })
            }
            itemsIndexed(payload.items, key = { index, _ -> "item-$index" }) { index, item ->
                val checked = index in selected
                val meta = listOf(formatQuantity(item.quantity, item.unit), item.category, item.recipeTitle, item.note)
                    .filter { !it.isNullOrEmpty() }
                    .joinToString(" · ")
                ImportItemRow(
                    name = item.name,
                    meta = meta,
                    hint = if (checked) planHint(entryByIndex[index], index) else null,
                    checked = checked,
                    onToggle = { selected = if (checked) selected - index else selected + index }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TargetCard(
    lists: List<ListEntity>,
    listTypes: List<Category>,
    targetValue: String,
    onTargetChange: (String) -> Unit,
    newName: String,
    onNewNameChange: (String) -> Unit,
    selectedType: String?,
    onTypeChange: (String?) -> Unit,
    newPrivate: Boolean,
    onPrivateChange: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var expanded by remember { mutableStateOf(false) }
            val current = lists.firstOrNull { it.id == targetValue }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = current?.let(::listLabel) ?: "Nouvelle liste",
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text("Ajouter à") },
                    leadingIcon = {
                        Icon(
                            if (current?.isPrivate == true) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = null
                        )
                    },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    lists.forEach { list ->
                        DropdownMenuItem(
                            text = { Text(listLabel(list), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (list.isPrivate) {
                                { Icon(Icons.Rounded.Lock, contentDescription = "Privée") }
                            } else {
                                null
                            },
                            onClick = {
                                onTargetChange(list.id)
                                expanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                    if (lists.isNotEmpty()) HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Nouvelle liste…") },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = {
                            onTargetChange(NEW_LIST)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
            }

            if (current == null) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = onNewNameChange,
                    label = { Text("Nom de la nouvelle liste") },
                    singleLine = true,
                    isError = newName.isBlank(),
                    supportingText = if (newName.isBlank()) {
                        { Text("Le nom ne peut pas être vide.") }
                    } else {
                        null
                    },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
                if (listTypes.isNotEmpty()) {
                    Text(
                        "Type (facultatif)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listTypes.forEach { category ->
                            val isSelected = category.name == selectedType
                            FilterChip(
                                selected = isSelected,
                                onClick = { onTypeChange(if (isSelected) null else category.name) },
                                label = { Text(category.name) },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
                SwitchRow(
                    icon = Icons.Rounded.Lock,
                    title = "Privée",
                    subtitle = PRIVATE_LIST_HINT,
                    checked = newPrivate,
                    onCheckedChange = onPrivateChange
                )
            }
        }
    }
}

private fun listLabel(list: ListEntity): String = if (list.type.isEmpty()) list.name else "${list.name} · ${list.type}"

@Composable
private fun SelectBar(payload: ImportPayload, selected: Set<Int>, onSelectAll: (Boolean) -> Unit) {
    val allSelected = selected.size == payload.items.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${selected.size}/${payload.items.size} sélectionné${if (selected.size > 1) "s" else ""}",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        TextButton(shapes = ButtonDefaults.shapes(), onClick = { onSelectAll(!allSelected) }) {
            Text(if (allSelected) "Tout décocher" else "Tout cocher")
        }
    }
}

@Composable
private fun ImportItemRow(name: String, meta: String, hint: String?, checked: Boolean, onToggle: () -> Unit) {
    ListItem(
        checked = checked,
        onCheckedChange = { onToggle() },
        leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
        supportingContent = if (meta.isNotEmpty() || hint != null) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (meta.isNotEmpty()) Text(meta)
                    if (hint != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                hint,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        } else {
            null
        },
        shapes = ListItemDefaults.shapes(shape = RoundedCornerShape(16.dp), selectedShape = RoundedCornerShape(20.dp)),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            selectedContentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Text(name)
    }
}
