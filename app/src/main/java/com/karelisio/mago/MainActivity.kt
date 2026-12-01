package com.karelisio.mago

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.karelisio.mago.ui.LocalAppContainer
import com.karelisio.mago.ui.MagoRoot
import com.karelisio.mago.ui.theme.MagoTheme
import com.karelisio.mago.widget.WidgetLaunch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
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
            CompositionLocalProvider(LocalAppContainer provides container) {
                MagoTheme(themeMode = themeMode) {
                    MagoRoot()
                }
            }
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
        // Valeurs par défaut d'androidx.activity pour la barre de navigation à 3 boutons.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
