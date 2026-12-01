package com.karelisio.mago.widget

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.karelisio.mago.MagoApp
import com.karelisio.mago.R
import com.karelisio.mago.ui.theme.DarkColors
import com.karelisio.mago.ui.theme.LightColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/**
 * Widget écran d'accueil (Jetpack Glance) : une liste (celle choisie dans
 * Réglages, sinon la plus ancienne), ses articles non cochés (20 au plus,
 * triés comme l'appli) avec une case à cocher. Lit uniquement Room
 * ([WidgetData]) ; mis à jour par [WidgetUpdater] après chaque modification
 * locale ou sync appliquée.
 */
class MagoWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(COMPACT, REGULAR))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val states = widgetStates(context)
        // Premier état lu avant la composition (pas d'écran vide), puis
        // suivi de Room tant que la session Glance est ouverte.
        val initial = try {
            states.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Lecture de l'état du widget impossible", e)
            WidgetState.NotPaired
        }
        provideContent {
            val state by states.collectAsState(initial)
            GlanceTheme(colors = widgetColors()) {
                WidgetContent(state)
            }
        }
    }

    companion object {
        private const val TAG = "MagoWidget"
        private val COMPACT = DpSize(110.dp, 110.dp)
        private val REGULAR = DpSize(200.dp, 110.dp)

        /** Flux d'état, sans exception remontée (une exception fermerait la session Glance). */
        internal fun widgetStates(context: Context): Flow<WidgetState> =
            (context.applicationContext as MagoApp).container.widgetData.state
                .catch { Log.w(TAG, "État du widget interrompu", it) }
    }
}

/** Récepteur déclaré dans le manifest (APPWIDGET_UPDATE, redimensionnement…). */
class MagoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MagoWidget()
}

/**
 * Case cochée dans le widget : écriture Room + file de sync (comme dans
 * l'appli), aucun appel réseau ici. La sync part par le mécanisme habituel,
 * et une sync WorkManager (contrainte réseau) est planifiée : elle survit à
 * la fin du processus, réveillé seulement le temps de ce callback.
 */
class ToggleItemAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // Tourne dans le processus de l'appli : une exception la fermerait.
        try {
            val itemId = parameters[ITEM_ID] ?: return
            val container = (context.applicationContext as MagoApp).container
            container.repository.toggleItem(itemId)
            container.syncScheduler.scheduleOnNetwork()
            MagoWidget().update(context, glanceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w("MagoWidget", "Coche depuis le widget impossible", e)
        }
    }

    companion object {
        val ITEM_ID = ActionParameters.Key<String>("item_id")
    }
}

/** Couleurs dynamiques du système à partir d'Android 12, sinon palette terracotta de l'appli. */
@Composable
private fun widgetColors() =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme.colors else FallbackColors

private val FallbackColors = ColorProviders(light = LightColors, dark = DarkColors)

@Composable
private fun WidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val compact = LocalSize.current.width < 160.dp
    val padding = if (compact) 12.dp else 16.dp
    var root = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(ImageProvider(R.drawable.mago_widget_background))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        root = root.cornerRadius(android.R.dimen.system_app_widget_background_radius)
    }
    when (state) {
        WidgetState.NotPaired -> MessageScreen(
            modifier = root.padding(padding).clickable(actionStartActivity(WidgetLaunch.openApp(context))),
            title = "Mago",
            message = "Ouvre Mago pour appairer ce téléphone"
        )
        WidgetState.NoList -> MessageScreen(
            modifier = root.padding(padding).clickable(actionStartActivity(WidgetLaunch.openApp(context))),
            title = "Aucune liste",
            message = "Ouvre Mago pour créer une liste"
        )
        is WidgetState.Showing -> Column(modifier = root.padding(start = padding, end = padding, top = padding)) {
            Header(state, compact)
            Spacer(GlanceModifier.height(8.dp))
            if (state.items.isEmpty()) {
                EmptyList(state)
            } else {
                ItemList(state)
            }
        }
    }
}

@Composable
private fun MessageScreen(modifier: GlanceModifier, title: String, message: String) {
    Column(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            provider = ImageProvider(R.drawable.mago_widget_logo),
            contentDescription = null,
            modifier = GlanceModifier.size(48.dp)
        )
        Spacer(GlanceModifier.height(8.dp))
        Text(
            text = title,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Text(
            text = message,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            ),
            maxLines = 3
        )
    }
}

@Composable
private fun Header(state: WidgetState.Showing, compact: Boolean) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity(WidgetLaunch.openList(context, state.listId)))
        ) {
            Text(
                text = state.listName,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (compact) 16.sp else 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Text(
                text = remainingLabel(state.total, state.remaining),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        // Pastille ronde à partir d'Android 12 ; avant (pas de coins arrondis), icône seule.
        val roundButton = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        var button = GlanceModifier.size(40.dp)
        if (roundButton) button = button.cornerRadius(20.dp).background(GlanceTheme.colors.primaryContainer)
        Box(
            modifier = button.clickable(actionStartActivity(WidgetLaunch.openApp(context))),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.mago_widget_ic_open),
                contentDescription = "Ouvrir Mago",
                colorFilter = ColorFilter.tint(
                    if (roundButton) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.primary
                ),
                modifier = GlanceModifier.size(if (roundButton) 20.dp else 24.dp)
            )
        }
    }
}

@Composable
private fun EmptyList(state: WidgetState.Showing) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(bottom = 16.dp)
            .clickable(actionStartActivity(WidgetLaunch.openList(context, state.listId))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emptyListMessage(state.total),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
        )
    }
}

@Composable
private fun ItemList(state: WidgetState.Showing) {
    val context = LocalContext.current
    val hidden = hiddenLabel(state.remaining, state.items.size)
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(state.items, itemId = { stableItemId(it.id) }) { item ->
            ItemRow(item)
        }
        if (hidden != null) {
            item(itemId = HIDDEN_ROW_ID) {
                Text(
                    text = hidden,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clickable(actionStartActivity(WidgetLaunch.openList(context, state.listId)))
                )
            }
        }
        // Marge basse dans la liste (pas sur la colonne) : le dernier article défile jusqu'au bord.
        item(itemId = BOTTOM_SPACER_ID) {
            Spacer(GlanceModifier.height(12.dp))
        }
    }
}

@Composable
private fun ItemRow(item: WidgetItem) {
    val toggle = actionRunCallback<ToggleItemAction>(actionParametersOf(ToggleItemAction.ITEM_ID to item.id))
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(toggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CheckBox(
            checked = false,
            onCheckedChange = toggle,
            text = item.name,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp),
            maxLines = 2,
            modifier = GlanceModifier.defaultWeight()
        )
        if (item.quantity.isNotEmpty()) {
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = item.quantity,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                maxLines = 1
            )
        }
    }
}

// Ids négatifs proches de 0 : jamais produits par stableItemId (>= 0), et hors de la plage
// réservée par Glance (< -2^62, dont Long.MIN_VALUE + 1 : exception, widget en erreur).
private const val HIDDEN_ROW_ID = -1L
private const val BOTTOM_SPACER_ID = -2L
