package com.karelisio.mago.widget

import android.content.Context
import android.content.Intent
import com.karelisio.mago.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Intents lancés par le widget vers [MainActivity]. */
object WidgetLaunch {
    const val ACTION_OPEN_LIST = "com.karelisio.mago.action.OPEN_LIST"
    const val EXTRA_LIST_ID = "com.karelisio.mago.extra.LIST_ID"

    /** Ouvre l'appli sur la liste [listId] (action dédiée : PendingIntent distinct de [openApp]). */
    fun openList(context: Context, listId: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_LIST)
            .putExtra(EXTRA_LIST_ID, listId)

    /** Ouvre l'appli là où elle en était (écran des listes au démarrage à froid). */
    fun openApp(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)

    /** Id de liste d'un intent [openList], sinon null. */
    fun listIdFrom(intent: Intent?): String? {
        if (intent?.action != ACTION_OPEN_LIST) return null
        return intent.getStringExtra(EXTRA_LIST_ID)?.takeIf { it.isNotEmpty() }
    }
}

/**
 * Demande d'ouverture d'une liste (tap sur le nom de la liste dans le
 * widget), gardée jusqu'à ce que la navigation la consomme : l'activité peut
 * la recevoir avant que la navigation soit composée (démarrage à froid).
 */
class ListOpenRequests {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    fun request(listId: String) {
        _pending.value = listId
    }

    /** Demande traitée (seulement si aucune plus récente n'est arrivée entre-temps). */
    fun consume(listId: String) {
        _pending.compareAndSet(listId, null)
    }

    fun clear() {
        _pending.value = null
    }
}
