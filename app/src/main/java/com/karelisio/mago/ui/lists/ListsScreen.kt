package com.karelisio.mago.ui.lists

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.repo.ListSection
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.LocalSplashGate
import com.karelisio.mago.ui.components.CollectMessages
import com.karelisio.mago.ui.components.ConfirmDialog
import com.karelisio.mago.ui.components.MagoSnackbarHost
import com.karelisio.mago.ui.components.MorphBlob
import com.karelisio.mago.ui.components.NameDialog
import com.karelisio.mago.ui.components.SyncIndicator
import com.karelisio.mago.ui.components.rememberPermissionStatus
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.navigation.sharedListBounds
import com.karelisio.mago.ui.theme.CascadeState
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.cascadeEnter
import com.karelisio.mago.ui.theme.rememberCascadeState
import com.karelisio.mago.ui.theme.toneColors
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

const val UNTYPED_SECTION_TITLE = "Sans type"

/**
 * Icône Réglages, avec une pastille si une autorisation importante manque
 * (optimisation batterie) ou si une mise à jour est disponible.
 */
@Composable
private fun SettingsButton(onClick: () -> Unit) {
    val permissions = rememberPermissionStatus()
    val update by LocalAppContainer.current.updateManager.available.collectAsStateWithLifecycle()
    val attention = permissions.needsAttention || update != null
    val label = when {
        update != null -> "Réglages (mise à jour disponible)"
        attention -> "Réglages (autorisation à vérifier)"
        else -> "Réglages"
    }
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        BadgedBox(badge = { if (attention) Badge() }) {
            Icon(Icons.Rounded.Settings, contentDescription = label)
        }
    }
}

/** Écran d'accueil : listes du foyer groupées par type. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListsScreen(onOpenList: (ListEntity) -> Unit, onOpenSettings: () -> Unit) {
    val viewModel = magoViewModel { ListsViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val lastListType by viewModel.lastListType.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectMessages(viewModel.messages, snackbarHostState)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    // FAB étendu en haut de la liste et dès qu'on remonte ; replié en descendant.
    val fabExpanded by remember {
        derivedStateOf { !listState.canScrollBackward || listState.lastScrolledBackward }
    }
    val cascade = rememberCascadeState(contentShown = !state.loading)
    val splashGate = LocalSplashGate.current
    LaunchedEffect(state.loading) { if (!state.loading) splashGate?.markReady() }

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ListEntity?>(null) }
    var deleting by remember { mutableStateOf<ListEntity?>(null) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Mago") },
                subtitle = { Text("Mes listes") },
                actions = {
                    SyncIndicator(state.syncStatus, state.pending, onClick = viewModel::syncNow)
                    SettingsButton(onClick = onOpenSettings)
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            if (!state.isEmpty) {
                ExtendedFloatingActionButton(
                    text = { Text("Nouvelle liste") },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    onClick = { showCreate = true },
                    expanded = fabExpanded
                )
            }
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
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
                state.isEmpty -> EmptyLists(
                    onCreate = { showCreate = true },
                    bottomPadding = padding.calculateBottomPadding()
                )
                else -> ListsContent(
                    state = state,
                    listState = listState,
                    cascade = cascade,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = padding.calculateBottomPadding() + 104.dp
                    ),
                    onOpenList = onOpenList,
                    onRename = { renaming = it },
                    onDelete = { deleting = it },
                    onMove = viewModel::moveList
                )
            }
        }
    }

    if (showCreate) {
        CreateListSheet(
            listTypes = state.listTypes,
            initialType = lastListType,
            onCreate = { name, type, isPrivate -> viewModel.createList(name, type, isPrivate) },
            onDismiss = { showCreate = false }
        )
    }
    renaming?.let { list ->
        NameDialog(
            title = "Renommer la liste",
            initial = list.name,
            confirmLabel = "Renommer",
            onConfirm = { name ->
                viewModel.renameList(list.id, name)
                renaming = null
            },
            onDismiss = { renaming = null }
        )
    }
    deleting?.let { list ->
        ConfirmDialog(
            title = "Supprimer « ${list.name} » ?",
            message = if (list.isPrivate) {
                "La liste et tous ses articles seront supprimés."
            } else {
                "La liste et tous ses articles seront supprimés pour tout le foyer."
            },
            confirmLabel = "Supprimer",
            onConfirm = {
                viewModel.deleteList(list.id)
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun ListsContent(
    state: ListsUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    cascade: CascadeState,
    contentPadding: PaddingValues,
    onOpenList: (ListEntity) -> Unit,
    onRename: (ListEntity) -> Unit,
    onDelete: (ListEntity) -> Unit,
    onMove: (id: String, newIndex: Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    // Ordre provisoire pendant un glisser-déposer (affichage immédiat), gardé
    // jusqu'à ce que Room renvoie l'ordre enregistré.
    var dragOrder by remember { mutableStateOf<DragOrder?>(null) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    val sections = remember(state.sections, dragOrder) { applyOrder(state.sections, dragOrder) }

    LaunchedEffect(state.sections) {
        val order = dragOrder
        if (order != null && draggingId == null && isOrderApplied(state.sections, order)) dragOrder = null
    }
    LaunchedEffect(draggingId, dragOrder) {
        if (draggingId == null && dragOrder != null) {
            delay(2_000)
            dragOrder = null
        }
    }

    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromId = from.key as? String ?: return@rememberReorderableLazyListState
        val toId = to.key as? String ?: return@rememberReorderableLazyListState
        val current = applyOrder(state.sections, dragOrder)
        val section = current.firstOrNull { s -> s.lists.any { it.id == fromId } }
            ?: return@rememberReorderableLazyListState
        // Seulement à l'intérieur d'une même section (même type).
        if (section.lists.none { it.id == toId }) return@rememberReorderableLazyListState
        dragOrder = DragOrder(section.type, moveId(section.lists.map { it.id }, fromId, toId))
        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        var flatIndex = 0
        sections.forEach { section ->
            val headerIndex = flatIndex++
            val firstListIndex = flatIndex
            flatIndex += section.lists.size
            item(key = "section:${section.type}", contentType = "header") {
                SectionHeader(section, Modifier.animateItem().cascadeEnter(cascade, headerIndex))
            }
            itemsIndexed(section.lists, key = { _, list -> list.id }, contentType = { _, _ -> "list" }) { index, list ->
                ReorderableItem(reorderState, key = list.id, modifier = Modifier.cascadeEnter(cascade, firstListIndex + index)) { isDragging ->
                    ListCard(
                        list = list,
                        remaining = state.remaining[list.id] ?: 0,
                        isDragging = isDragging,
                        onClick = { onOpenList(list) },
                        onRename = { onRename(list) },
                        onDelete = if (list.ownerId == state.memberId) ({ onDelete(list) }) else null,
                        onMoveUp = if (index > 0) ({ onMove(list.id, index - 1) }) else null,
                        onMoveDown = if (index < section.lists.lastIndex) ({ onMove(list.id, index + 1) }) else null,
                        modifier = Modifier
                            .sharedListBounds(list.id)
                            .longPressDraggableHandle(
                                onDragStarted = {
                                    draggingId = list.id
                                    haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                },
                                onDragStopped = {
                                    draggingId = null
                                    haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    val order = dragOrder
                                    if (order != null) {
                                        if (isOrderApplied(state.sections, order)) {
                                            dragOrder = null
                                        } else {
                                            onMove(list.id, order.ids.indexOf(list.id))
                                        }
                                    }
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: ListSection, modifier: Modifier = Modifier) {
    val tone = toneColors(section.type)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 16.dp, bottom = 0.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(tone.content)
        )
        Text(
            text = section.type.ifEmpty { UNTYPED_SECTION_TITLE },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyLists(onCreate: () -> Unit, bottomPadding: androidx.compose.ui.unit.Dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 48.dp, bottom = bottomPadding + 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        MorphBlob(
            start = MaterialShapes.Cookie9Sided,
            end = MaterialShapes.SoftBurst,
            color = MaterialTheme.colorScheme.primaryContainer,
            animate = LocalAnimationsEnabled.current,
            modifier = Modifier.size(160.dp)
        ) {
            Icon(
                Icons.Rounded.ShoppingBasket,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Aucune liste pour l’instant",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center
        )
        Text(
            "Crée ta première liste : elle est partagée avec ton foyer et se met à jour sur les deux téléphones.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(onClick = onCreate, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Créer une liste")
        }
    }
}
