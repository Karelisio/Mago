package com.karelisio.mago.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.ui.navigation.MagoNavHost
import com.karelisio.mago.ui.pairing.PairingScreen

/** Appairage tant qu'aucune session n'est enregistrée, sinon l'appli (listes, réglages). */
@Composable
fun MagoRoot() {
    val sessionStore = LocalAppContainer.current.sessionStore
    val session by sessionStore.session.collectAsStateWithLifecycle()
    AnimatedContent(
        targetState = session != null,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "root"
    ) { paired ->
        if (paired) MagoNavHost() else PairingScreen()
    }
}
