package com.karelisio.mago.ui.importer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.karelisio.mago.importer.ImportEvent
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.navigation.ListRoute
import com.karelisio.mago.ui.navigation.ListsRoute
import kotlinx.coroutines.launch

/**
 * Imports externes au-dessus de la navigation appairée : écran de
 * confirmation (plein écran, glisse depuis le bas), navigation vers la liste
 * importée et snackbars (« Annuler »). Monté seulement avec une session.
 */
@Composable
fun ImportHost(navController: NavController, snackbarHostState: SnackbarHostState) {
    val coordinator = LocalAppContainer.current.importCoordinator
    val viewModel = magoViewModel { ImportViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lastImportListId by viewModel.lastImportListId.collectAsStateWithLifecycle()
    val lastListType by viewModel.lastListType.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(coordinator, navController, snackbarHostState) {
        coordinator.events.collect { event ->
            when (event) {
                is ImportEvent.OpenList -> navController.navigate(ListRoute(event.listId)) {
                    popUpTo(ListsRoute)
                    launchSingleTop = true
                }
                ImportEvent.OpenHome -> navController.popBackStack(ListsRoute, inclusive = false)
                is ImportEvent.Message -> scope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = event.text,
                        actionLabel = event.actionLabel,
                        duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) event.onAction?.invoke()
                }
            }
        }
    }

    AnimatedContent(
        targetState = state,
        contentKey = { screen ->
            when (screen) {
                ImportScreenState.Hidden -> "hidden"
                is ImportScreenState.Loading -> "loading-${screen.pending.id}"
                is ImportScreenState.Confirm -> "confirm-${screen.pending.id}"
            }
        },
        transitionSpec = {
            when {
                initialState == ImportScreenState.Hidden ->
                    (slideInVertically { it / 3 } + fadeIn()) togetherWith fadeOut()
                targetState == ImportScreenState.Hidden ->
                    fadeIn() togetherWith (slideOutVertically { it / 3 } + fadeOut())
                else -> fadeIn() togetherWith fadeOut()
            } using null
        },
        label = "import"
    ) { screen ->
        when (screen) {
            ImportScreenState.Hidden -> Unit
            is ImportScreenState.Loading -> ImportLoadingScreen(
                pending = screen.pending,
                queuedCount = screen.queuedCount,
                onCancel = { viewModel.cancel(screen.pending) }
            )
            is ImportScreenState.Confirm -> ImportConfirmScreen(
                pending = screen.pending,
                queuedCount = screen.queuedCount,
                lists = screen.lists,
                listTypes = screen.listTypes,
                itemCategories = screen.itemCategories,
                lastImportListId = lastImportListId,
                lastListType = lastListType,
                itemsOf = viewModel::items,
                onCancel = { viewModel.cancel(screen.pending) },
                onConfirm = { args -> viewModel.confirm(screen.pending, args) }
            )
        }
    }
}
