package com.karelisio.mago.ui.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.karelisio.mago.ui.components.CollectMessages
import com.karelisio.mago.ui.components.MagoSnackbarHost
import com.karelisio.mago.ui.components.ConfirmDialog
import com.karelisio.mago.ui.components.NameDialog
import com.karelisio.mago.ui.components.SyncIndicator
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.navigation.sharedListBounds
import com.karelisio.mago.ui.plural

/** Écran d'une liste : articles par catégorie, cochés en bas, saisie rapide. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListScreen(listId: String, onBack: () -> Unit) {
    val viewModel = magoViewModel(key = "list-$listId") { ListViewModel(it, listId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.quickCategory.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectMessages(viewModel.messages, snackbarHostState)

    // Liste supprimée (par moi ou par l'autre personne) : retour à l'accueil.
    LaunchedEffect(state.missing) { if (state.missing) onBack() }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val focusRequester = remember { FocusRequester() }
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var checkedExpanded by rememberSaveable { mutableStateOf(true) }
    val listName = state.list?.name.orEmpty()

    Scaffold(
        modifier = Modifier
            .sharedListBounds(listId)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(listName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (state.list?.isPrivate == true) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Liste privée", modifier = Modifier.size(20.dp))
                        }
                    }
                },
                subtitle = {
                    Text(
                        if (state.content.isEmpty) "Aucun article" else plural(state.content.remaining, "article") + " à acheter"
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour aux listes")
                    }
                },
                actions = {
                    SyncIndicator(state.syncStatus, state.pending, onClick = viewModel::syncNow)
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    state.content.groups.forEach { group ->
                        stickyHeader(key = group.key, contentType = "header") {
                            GroupHeader(group.title)
                        }
                        itemRows(group.items, viewModel::toggle) { editingId = it.id }
                    }
                    if (state.content.checked.isNotEmpty()) {
                        item(key = "checked-header", contentType = "checkedHeader") {
                            CheckedHeader(
                                count = state.content.checked.size,
                                expanded = checkedExpanded,
                                onToggle = { checkedExpanded = !checkedExpanded },
                                onClear = { confirmClear = true },
                                modifier = Modifier.animateItem()
                            )
                        }
                        if (checkedExpanded) itemRows(state.content.checked, viewModel::toggle) { editingId = it.id }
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

private fun LazyListScope.itemRows(
    items: List<ItemEntity>,
    onToggle: (String) -> Unit,
    onEdit: (ItemEntity) -> Unit
) {
    itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "item" }) { index, item ->
        ItemRow(
            item = item,
            index = index,
            count = items.size,
            onToggle = { onToggle(item.id) },
            onEdit = { onEdit(item) },
            modifier = Modifier
                .animateItem()
                .padding(vertical = 1.dp)
        )
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 8.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() }
    )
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = 48.dp)
            .padding(start = 8.dp)
            .semantics {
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
            "Cochés ($count)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        TextButton(onClick = onClear) { Text("Vider") }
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
        Box(
            modifier = Modifier
                .size(136.dp)
                .clip(MaterialShapes.Clover4Leaf.toShape())
                .background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = null,
                modifier = Modifier.size(60.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        Text("Cette liste est vide", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            "Ajoute un premier article avec le champ en bas de l’écran.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
