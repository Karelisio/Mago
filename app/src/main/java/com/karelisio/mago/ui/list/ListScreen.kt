@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.ui.components.AnimatedCounter
import com.karelisio.mago.ui.components.CollectMessages
import com.karelisio.mago.ui.components.ConfirmDialog
import com.karelisio.mago.ui.components.ListAvatar
import com.karelisio.mago.ui.components.MagoSnackbarHost
import com.karelisio.mago.ui.components.MorphBlob
import com.karelisio.mago.ui.components.NameDialog
import com.karelisio.mago.ui.components.SyncIndicator
import com.karelisio.mago.ui.lists.remainingSuffix
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.navigation.sharedListAvatar
import com.karelisio.mago.ui.navigation.sharedListBounds
import com.karelisio.mago.ui.navigation.sharedListName
import com.karelisio.mago.ui.plural
import com.karelisio.mago.ui.theme.CascadeState
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.MagoSprings
import com.karelisio.mago.ui.theme.cascadeEnter
import com.karelisio.mago.ui.theme.rememberCascadeState
import com.karelisio.mago.ui.theme.toneColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Écran d'une liste : articles par catégorie, cochés en bas, saisie rapide. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListScreen(listId: String, onBack: () -> Unit, initialName: String = "", initialType: String = "") {
    val viewModel = magoViewModel(key = "list-$listId") { ListViewModel(it, listId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.quickCategory.collectAsStateWithLifecycle()
    val justAdded by viewModel.justAdded.collectAsStateWithLifecycle()
    val animations = LocalAnimationsEnabled.current
    val snackbarHostState = remember { SnackbarHostState() }
    CollectMessages(viewModel.messages, snackbarHostState)

    // Liste supprimée (par moi ou par l'autre personne) : retour à l'accueil.
    LaunchedEffect(state.missing) { if (state.missing) onBack() }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val cascade = rememberCascadeState(contentShown = !state.loading)
    val focusRequester = remember { FocusRequester() }
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var checkedExpanded by rememberSaveable { mutableStateOf(true) }
    val listName = state.list?.name ?: initialName
    val listType = state.list?.type ?: initialType
    val onToggle: (String) -> Unit = { id -> viewModel.toggle(id, if (animations) CHECK_SETTLE_MS else 0L) }

    // Article ajouté par la saisie rapide : on le fait défiler à l'écran s'il
    // est hors champ, puis on oublie l'animation d'apparition.
    LaunchedEffect(justAdded) {
        val id = justAdded ?: return@LaunchedEffect
        val index = withTimeoutOrNull(2_000) {
            snapshotFlow { flatIndexOf(state.content, id, checkedExpanded) }.first { it >= 0 }
        }
        if (index != null) {
            withFrameNanos { } // la ligne est composée et placée
            revealItem(listState, id, index, animations)
        }
        delay(ENTRANCE_MEMORY_MS)
        viewModel.consumeJustAdded(id)
    }

    Scaffold(
        modifier = Modifier
            .sharedListBounds(listId, isScreen = true)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            // Barre à une ligne : le nom y garde le style de la carte (titleLarge),
            // il glisse de la carte à la barre sans changer de taille.
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ListAvatar(
                            listId = listId,
                            name = listName,
                            tone = toneColors(listType),
                            size = 32.dp,
                            modifier = Modifier.sharedListAvatar(listId)
                        )
                        Text(
                            listName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .sharedListName(listId)
                        )
                        if (state.list?.isPrivate == true) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Liste privée", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                subtitle = {
                    ListSubtitle(
                        empty = state.content.isEmpty,
                        remaining = state.content.remaining,
                        modifier = Modifier.padding(start = 44.dp)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour aux listes")
                    }
                },
                actions = {
                    SyncIndicator(state.syncStatus, state.pending, onClick = viewModel::syncNow)
                    Box {
                        IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Actions de la liste")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Renommer") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    renaming = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Vider les articles cochés") },
                                leadingIcon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
                                enabled = state.content.checked.isNotEmpty(),
                                onClick = {
                                    menuOpen = false
                                    confirmClear = true
                                }
                            )
                            if (state.isOwner) {
                                DropdownMenuItem(
                                    text = { Text("Supprimer la liste", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = {
                                        menuOpen = false
                                        confirmDelete = true
                                    }
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        bottomBar = {
            QuickAddBar(
                name = viewModel.quickName,
                onNameChange = viewModel::onQuickNameChange,
                qty = viewModel.quickQty,
                onQtyChange = viewModel::onQuickQtyChange,
                qtyError = viewModel.quickQtyError,
                unit = viewModel.quickUnit,
                onUnitChange = viewModel::onQuickUnitChange,
                categories = state.itemCategories,
                selectedCategory = effectiveCategory(selectedCategory, state.itemCategories),
                onCategoryToggle = viewModel::onQuickCategoryToggle,
                onAdd = { viewModel.addQuickItem() },
                focusRequester = focusRequester
            )
        },
        snackbarHost = { MagoSnackbarHost(snackbarHostState) }
    ) { padding ->
        val pullState = rememberPullToRefreshState()
        val layoutDirection = LocalLayoutDirection.current
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = viewModel::refresh,
            state = pullState,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding(),
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection)
                ),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        ) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                state.content.isEmpty -> EmptyList()
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val rows = RowContext(cascade, justAdded, animations, onToggle) { editingId = it.id }
                    var flatIndex = 0
                    state.content.groups.forEach { group ->
                        val headerIndex = flatIndex++
                        stickyHeader(key = group.key, contentType = "header") {
                            GroupHeader(group.title, Modifier.cascadeEnter(cascade, headerIndex))
                        }
                        itemRows(group.items, firstIndex = flatIndex, rows)
                        flatIndex += group.items.size
                    }
                    if (state.content.checked.isNotEmpty()) {
                        val headerIndex = flatIndex++
                        item(key = "checked-header", contentType = "checkedHeader") {
                            CheckedHeader(
                                count = state.content.checked.size,
                                expanded = checkedExpanded,
                                onToggle = { checkedExpanded = !checkedExpanded },
                                onClear = { confirmClear = true },
                                modifier = Modifier
                                    .animateItem(placementSpec = if (animations) MagoSprings.checkPlacement else null)
                                    .cascadeEnter(cascade, headerIndex)
                            )
                        }
                        if (checkedExpanded) itemRows(state.content.checked, firstIndex = flatIndex, rows)
                    }
                }
            }
        }
    }

    editingId?.let { id ->
        val item = (state.content.groups.flatMap { it.items } + state.content.checked).firstOrNull { it.id == id }
        if (item == null) {
            // Article supprimé entre-temps (ici ou par l'autre personne).
            LaunchedEffect(id, state.loading) { if (!state.loading) editingId = null }
        } else {
            EditItemSheet(
                item = item,
                categories = state.itemCategories,
                onSave = { name, qty, unit, category -> viewModel.editItem(item.id, name, qty, unit, category) },
                onDelete = { viewModel.deleteItem(item.id) },
                onDismiss = { editingId = null }
            )
        }
    }
    if (renaming) {
        NameDialog(
            title = "Renommer la liste",
            initial = listName,
            confirmLabel = "Renommer",
            onConfirm = {
                viewModel.renameList(it)
                renaming = false
            },
            onDismiss = { renaming = false }
        )
    }
    if (confirmClear) {
        val count = state.content.checked.size
        ConfirmDialog(
            title = "Vider les articles cochés ?",
            message = "${plural(count, "article coché sera retiré", "articles cochés seront retirés")} de la liste.",
            confirmLabel = "Vider",
            onConfirm = {
                viewModel.clearCompleted()
                confirmClear = false
            },
            onDismiss = { confirmClear = false }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Supprimer « $listName » ?",
            message = if (state.list?.isPrivate == true) {
                "La liste et tous ses articles seront supprimés."
            } else {
                "La liste et tous ses articles seront supprimés pour tout le foyer."
            },
            confirmLabel = "Supprimer",
            onConfirm = {
                viewModel.deleteList()
                confirmDelete = false
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

/** Délai pendant lequel un article coché reste à sa place (coche visible) avant de glisser. */
const val CHECK_SETTLE_MS = 400L

/** Durée pendant laquelle l'article ajouté garde son animation d'apparition (s'il revient à l'écran). */
private const val ENTRANCE_MEMORY_MS = 1_200L

/**
 * Amène la ligne [id] (rang [index]) entièrement à l'écran, au plus court :
 * en bas de l'écran si elle est en dessous, sous l'en-tête si elle est au-dessus.
 */
private suspend fun revealItem(listState: LazyListState, id: String, index: Int, animate: Boolean) {
    suspend fun scrollBy(delta: Float) {
        if (animate) listState.animateScrollBy(delta) else listState.scrollBy(delta)
    }
    repeat(2) { // une estimation, puis une correction sur la mise en page réelle
        val layout = listState.layoutInfo
        val visibleItems = layout.visibleItemsInfo
        if (visibleItems.isEmpty()) return
        val end = layout.viewportEndOffset - layout.afterContentPadding
        val row = visibleItems.firstOrNull { it.key == id }
        if (row != null) {
            when {
                row.offset + row.size > end -> scrollBy((row.offset + row.size - end).toFloat())
                row.offset < 0 -> scrollBy(row.offset.toFloat() - visibleItems.first().size)
                else -> return
            }
            return@repeat
        }
        val last = visibleItems.last()
        if (index > last.index) {
            val average = visibleItems.sumOf { it.size } / visibleItems.size
            scrollBy((last.offset + last.size - end + (index - last.index) * average).toFloat())
        } else {
            // Au-dessus : l'élément précédent (souvent l'en-tête) en haut, la ligne juste dessous.
            val target = (index - 1).coerceAtLeast(0)
            if (animate) listState.animateScrollToItem(target) else listState.scrollToItem(target)
        }
    }
}

/** Ce que les lignes d'articles partagent (évite de longues listes de paramètres). */
private class RowContext(
    val cascade: CascadeState,
    val justAdded: String?,
    val animations: Boolean,
    val onToggle: (String) -> Unit,
    val onEdit: (ItemEntity) -> Unit
)

private fun LazyListScope.itemRows(items: List<ItemEntity>, firstIndex: Int, rows: RowContext) {
    itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "item" }) { index, item ->
        val isNew = item.id == rows.justAdded
        ItemRow(
            item = item,
            index = index,
            count = items.size,
            onToggle = { rows.onToggle(item.id) },
            onEdit = { rows.onEdit(item) },
            entrance = isNew,
            modifier = Modifier
                .animateItem(
                    // L'article ajouté a sa propre apparition (depuis la saisie).
                    fadeInSpec = if (isNew) null else tween(220),
                    placementSpec = if (rows.animations) MagoSprings.checkPlacement else null
                )
                .cascadeEnter(rows.cascade, firstIndex + index)
                .padding(vertical = 1.dp)
        )
    }
}

/** En-tête de catégorie collant : fond opaque (les lignes passent dessous sans transparaître). */
@Composable
private fun GroupHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 8.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/** « 3 articles à acheter » (nombre animé) ou « Aucun article ». */
@Composable
private fun ListSubtitle(empty: Boolean, remaining: Int, modifier: Modifier = Modifier) {
    Row(modifier.semantics(mergeDescendants = true) {}) {
        when {
            empty -> Text("Aucun article")
            remaining == 0 -> Text("Tout est coché")
            else -> {
                AnimatedCounter(remaining)
                Text(" " + remainingSuffix(remaining))
            }
        }
    }
}

@Composable
private fun CheckedHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(if (expanded) 0f else -90f, label = "chevron")
    // Section « Cochés » : séparée des articles à acheter par un filet et
    // une pastille tonale, pour qu'on la repère d'un coup d'œil en bas.
    Column(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp)) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Row(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onToggle)
                .heightIn(min = 48.dp)
                .padding(start = 8.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    stateDescription = if (expanded) "Déplié" else "Replié"
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.rotate(rotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Cochés",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                AnimatedCounter(
                    count,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClear, shapes = ButtonDefaults.shapes()) { Text("Vider") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyList() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        MorphBlob(
            start = MaterialShapes.Clover4Leaf,
            end = MaterialShapes.Clover8Leaf,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            animate = LocalAnimationsEnabled.current,
            modifier = Modifier.size(136.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = null,
                modifier = Modifier.size(60.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        Text("Cette liste est vide", style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        Text(
            "Ajoute un premier article avec le champ en bas de l’écran.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
