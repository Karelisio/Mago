package com.karelisio.mago.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/**
 * Snackbars de l'appli (import externe : « N articles ajoutés… Annuler »),
 * indépendants de l'écran affiché. Null hors de la navigation appairée.
 */
val LocalAppSnackbarHostState = staticCompositionLocalOf<SnackbarHostState?> { null }

/**
 * Hôte de snackbars d'un écran : ceux de l'écran et ceux de l'appli, placés
 * par le Scaffold (au-dessus du FAB ou de la barre du bas). Ceux de l'appli
 * ne s'affichent que sur l'écran au premier plan (pas en double pendant une
 * transition) ; un snackbar sans hôte attend qu'un écran l'affiche.
 */
@Composable
fun MagoSnackbarHost(screenState: SnackbarHostState) {
    val appState = LocalAppSnackbarHostState.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    Column {
        if (appState != null && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) SnackbarHost(appState)
        SnackbarHost(screenState)
    }
}
