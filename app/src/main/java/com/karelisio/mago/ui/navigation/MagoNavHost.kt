package com.karelisio.mago.ui.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.components.LocalAppSnackbarHostState
import com.karelisio.mago.ui.importer.ImportHost
import com.karelisio.mago.ui.list.ListScreen
import com.karelisio.mago.ui.lists.ListsScreen
import com.karelisio.mago.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

@Serializable
data object ListsRoute

@Serializable
data class ListRoute(
    val listId: String,
    /** Nom et type connus à l'ouverture depuis une carte : affichés dès la première image (élément partagé). */
    val name: String = "",
    val type: String = ""
)

@Serializable
data object SettingsRoute

/**
 * Navigation de l'appli appairée. Le geste retour prédictif est géré par
 * navigation-compose (transitions « pop » jouées au rythme du geste).
 */
@Composable
fun MagoNavHost() {
    val navController = rememberNavController()
    val appSnackbarHostState = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalAppSnackbarHostState provides appSnackbarHostState) {
        Box(Modifier.fillMaxSize()) {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                    NavHost(
                        navController = navController,
                        startDestination = ListsRoute,
                        // Listes ↔ liste : la carte se transforme en écran (éléments
                        // partagés), le reste passe en fondu enchaîné.
                        enterTransition = { fadeThroughIn() },
                        exitTransition = { fadeThroughOut() },
                        popEnterTransition = { fadeThroughIn() },
                        popExitTransition = { fadeThroughOut() }
                    ) {
                        composable<ListsRoute>(
                            // Vers / depuis Réglages : axe horizontal partagé.
                            exitTransition = {
                                if (targetState.destination.hasRoute<SettingsRoute>()) sharedAxisXOut(forward = true) else fadeThroughOut()
                            },
                            popEnterTransition = {
                                if (initialState.destination.hasRoute<SettingsRoute>()) sharedAxisXIn(forward = false) else fadeThroughIn()
                            }
                        ) { entry ->
                            CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                                ListsScreen(
                                    onOpenList = { list ->
                                        if (entry.isResumed()) navController.navigate(ListRoute(list.id, list.name, list.type))
                                    },
                                    onOpenSettings = { if (entry.isResumed()) navController.navigate(SettingsRoute) }
                                )
                            }
                        }
                        composable<ListRoute> { entry ->
                            val route = entry.toRoute<ListRoute>()
                            CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                                ListScreen(
                                    listId = route.listId,
                                    initialName = route.name,
                                    initialType = route.type,
                                    onBack = dropUnlessResumed { navController.popBackStack() }
                                )
                            }
                        }
                        composable<SettingsRoute>(
                            enterTransition = { sharedAxisXIn(forward = true) },
                            popExitTransition = { sharedAxisXOut(forward = false) }
                        ) {
                            CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                                SettingsScreen(onBack = dropUnlessResumed { navController.popBackStack() })
                            }
                        }
                    }
                }
            }
            // Imports externes (mago://import) : au-dessus de la navigation.
            ImportHost(navController, appSnackbarHostState)
        }
    }
    // Tap sur le nom de la liste dans le widget (gardé jusqu'ici au démarrage à froid).
    val openRequests = LocalAppContainer.current.listOpenRequests
    LaunchedEffect(openRequests, navController) {
        openRequests.pending.filterNotNull().collect { listId ->
            navController.navigate(ListRoute(listId)) {
                popUpTo(ListsRoute)
                launchSingleTop = true
            }
            openRequests.consume(listId)
        }
    }
}

/** Évite les doubles navigations (double appui pendant une transition). */
private fun NavBackStackEntry.isResumed(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
