package com.karelisio.mago

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.system.SystemSettings
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.LocalSplashGate
import com.karelisio.mago.ui.MagoRoot
import com.karelisio.mago.ui.SplashGate
import com.karelisio.mago.ui.theme.MagoTheme
import com.karelisio.mago.widget.WidgetLaunch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        val splashGate = SplashGate(SystemClock.uptimeMillis())
        // Recréation (rotation…) : contenu déjà en mémoire, pas de splash prolongé.
        if (savedInstanceState != null) splashGate.markReady()
        splash.setKeepOnScreenCondition { splashGate.keepOnScreen(SystemClock.uptimeMillis()) }
        splash.setOnExitAnimationListener(::animateSplashExit)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val container = (application as MagoApp).container
        // Toute livraison dans onCreate compte comme « au lancement » : c'est
        // là qu'Android rejoue l'intent d'origine après la mort du processus.
        // Recréation (rotation, retour après la mort du processus) : l'intent
        // d'origine est relivré, la liste demandée par le widget a déjà été ouverte.
        if (!handleWidgetIntent(intent, restored = savedInstanceState != null)) {
            handleImportIntent(intent, fromLaunch = true)
        }
        setContent {
            val themeMode by container.prefsStore.theme.collectAsStateWithLifecycle()
            val dark = themeMode.isDark(isSystemInDarkTheme())
            // Icônes des barres système selon le thème effectif (préférence
            // de l'appli, sinon système), réappliqué à chaque changement.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark }
                )
                onDispose {}
            }
            CompositionLocalProvider(LocalAppContainer provides container, LocalSplashGate provides splashGate) {
                MagoTheme(themeMode = themeMode) {
                    MagoRoot()
                }
            }
        }
    }

    /**
     * Sortie du splash : l'icône grossit et s'estompe pendant que le fond
     * s'efface (rien si « Supprimer les animations »). Toute erreur (vue
     * d'icône absente chez certains constructeurs) retire simplement le splash.
     */
    private fun animateSplashExit(provider: SplashScreenViewProvider) {
        if (SystemSettings.animationsDisabled(this)) {
            provider.remove()
            return
        }
        try {
            // Laisse l'icône animée finir son tracé (attente plafonnée).
            val iconEnd = provider.iconAnimationStartMillis + provider.iconAnimationDurationMillis
            val wait = (iconEnd - SystemClock.uptimeMillis()).coerceIn(0L, SPLASH_MAX_ICON_WAIT_MS)
            val interpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
            provider.iconView.animate()
                .setStartDelay(wait)
                .scaleX(1.6f)
                .scaleY(1.6f)
                .alpha(0f)
                .setInterpolator(interpolator)
                .setDuration(SPLASH_EXIT_MS)
                .start()
            provider.view.animate()
                .alpha(0f)
                .setStartDelay(wait + SPLASH_EXIT_MS / 3)
                .setDuration(SPLASH_EXIT_MS * 2 / 3)
                .setInterpolator(interpolator)
                .withEndAction { provider.remove() }
                .start()
        } catch (e: RuntimeException) {
            Log.w("Mago", "Animation de sortie du splash impossible", e)
            provider.remove()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!handleWidgetIntent(intent, restored = false)) handleImportIntent(intent, fromLaunch = false)
    }

    /** Tap sur le nom de la liste dans le widget → cette liste. Renvoie true si l'intent venait du widget. */
    private fun handleWidgetIntent(intent: Intent?, restored: Boolean): Boolean {
        val listId = WidgetLaunch.listIdFrom(intent) ?: return false
        val container = (application as MagoApp).container
        val fromHistory = intent!!.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!restored && !fromHistory && container.sessionStore.session.value != null) {
            container.listOpenRequests.request(listId)
        }
        return true
    }

    /** Deep link mago://import → file d'imports (les autres URL sont ignorées). */
    private fun handleImportIntent(intent: Intent?, fromLaunch: Boolean) {
        if (intent == null) return
        // Relance depuis les récents : l'intent d'origine est rejoué, jamais une nouvelle demande.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val url = intent.dataString ?: return
        (application as MagoApp).container.importCoordinator.receive(url, fromLaunch)
    }

    private companion object {
        const val SPLASH_EXIT_MS = 320L
        const val SPLASH_MAX_ICON_WAIT_MS = 300L

        // Valeurs par défaut d'androidx.activity pour la barre de navigation à 3 boutons.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
