package com.karelisio.mago

import android.app.Application
import android.util.Log
import androidx.lifecycle.ProcessLifecycleOwner
import com.karelisio.mago.data.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class MagoApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Reprise unique d'une installation Capacitor, avant tout le reste
        // (session et file doivent être là avant la première sync). Le test
        // ne lit que les préférences ; Room n'est ouvert que s'il y a
        // vraiment quelque chose à reprendre (une seule fois).
        val migration = container.capacitorMigration
        if (migration.hasLegacyData()) {
            try {
                runBlocking(Dispatchers.IO) { migration.run() }
            } catch (e: Exception) {
                // Clés conservées : nouvel essai au prochain démarrage.
                Log.e("MagoApp", "Reprise Capacitor échouée", e)
            }
        }
        container.syncTriggers.start(ProcessLifecycleOwner.get())
        // Jeton FCM envoyé au Worker si besoin (démarrage appairé, puis à chaque appairage).
        container.pushTokens.start()
        // Widget redessiné après chaque modification locale ou sync, y compris
        // processus réveillé en arrière-plan (push, WorkManager).
        container.widgetUpdater.start()
    }
}
