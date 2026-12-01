package com.karelisio.mago.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.ui.navigation.MagoNavHost
import com.karelisio.mago.ui.onboarding.OnboardingScreen
import com.karelisio.mago.ui.onboarding.RootScreen
import com.karelisio.mago.ui.onboarding.rootScreen
import com.karelisio.mago.ui.pairing.PairingScreen
import com.karelisio.mago.ui.update.UpdateHost

/**
 * Onboarding (installation neuve seulement), puis appairage tant qu'aucune
 * session n'est enregistrée, sinon l'appli (listes, réglages). Les mises à
 * jour sont vérifiées dans tous les cas.
 */
@Composable
fun MagoRoot() {
    val container = LocalAppContainer.current
    val session by container.sessionStore.session.collectAsStateWithLifecycle()
    val onboardingDone by container.prefsStore.onboardingDone.collectAsStateWithLifecycle()
    // Fixé au démarrage : la reprise Capacitor a lieu dans MagoApp.onCreate.
    val migrated = remember { container.sessionStore.migratedFromCapacitor }
    val screen = rootScreen(hasSession = session != null, migratedFromCapacitor = migrated, onboardingDone = onboardingDone)
    // Onboarding / appairage : rien à charger, le splash peut partir. L'appli
    // appairée libère le splash à la première émission de ses listes.
    val splashGate = LocalSplashGate.current
    LaunchedEffect(screen) { if (screen != RootScreen.APP) splashGate?.markReady() }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "root"
        ) { target ->
            when (target) {
                RootScreen.ONBOARDING -> OnboardingScreen(onDone = container.prefsStore::setOnboardingDone)
                RootScreen.PAIRING -> PairingScreen()
                RootScreen.APP -> MagoNavHost()
            }
        }
        UpdateHost(showPrompt = screen != RootScreen.ONBOARDING)
    }
}
