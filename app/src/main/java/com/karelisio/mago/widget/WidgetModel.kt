package com.karelisio.mago.widget

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.repo.frenchCollator
import com.karelisio.mago.data.repo.itemComparator
import com.karelisio.mago.ui.plural
import com.karelisio.mago.ui.quantityLabel
import java.text.Collator
import java.util.UUID

// Logique pure du widget (sans Android ni Glance), testée par WidgetModelTest.

/** Nombre maximal d'articles affichés par le widget (non cochés, triés comme l'appli). */
const val WIDGET_MAX_ITEMS = 20

/** Ce que le widget affiche. */
sealed interface WidgetState {
    /** Pas de session : écran d'attente (« Ouvre Mago pour appairer ce téléphone »). */
    data object NotPaired : WidgetState

    /** Appairé mais aucune liste vivante. */
    data object NoList : WidgetState

    data class Showing(
        val listId: String,
        val listName: String,
        /** Articles vivants de la liste, cochés compris. */
        val total: Int,
        /** Articles vivants non cochés (tous, pas seulement ceux affichés). */
        val remaining: Int,
        /** Au plus [WIDGET_MAX_ITEMS] articles non cochés, triés par [itemComparator]. */
        val items: List<WidgetItem>
    ) : WidgetState
}

/** Une ligne du widget : [quantity] = « 1,5 kg », « 3 », « kg » ou « ». */
data class WidgetItem(val id: String, val name: String, val quantity: String)

/**
 * Liste du widget : celle choisie dans Réglages ([preferredId]) si elle est
 * encore vivante, sinon la plus ancienne par `created_at` (puis id), même tri
 * que `MagoRepository.lists`. Null s'il n'y a aucune liste vivante.
 */
fun pickWidgetList(lists: List<ListEntity>, preferredId: String?): ListEntity? {
    val live = lists.filter { it.deletedAt == null }
    return live.firstOrNull { preferredId != null && it.id == preferredId }
        ?: live.minWithOrNull(compareBy<ListEntity>({ it.createdAt }, { it.id }))
}

/** État affiché pour [list] et ses articles (les supprimés sont ignorés). */
fun buildWidgetState(
    list: ListEntity,
    items: List<ItemEntity>,
    collator: Collator = frenchCollator()
): WidgetState.Showing {
    val live = items.filter { it.deletedAt == null && it.listId == list.id }
    val unchecked = live.filter { !it.completed }
    return WidgetState.Showing(
        listId = list.id,
        listName = list.name,
        total = live.size,
        remaining = unchecked.size,
        items = unchecked
            .sortedWith(itemComparator(collator))
            .take(WIDGET_MAX_ITEMS)
            .map { WidgetItem(it.id, it.name, quantityLabel(it)) }
    )
}

/** Compteur sous le nom de la liste : « Liste vide », « Tout est coché », « 1 restant », « 3 restants ». */
fun remainingLabel(total: Int, remaining: Int): String = when {
    total <= 0 -> "Liste vide"
    remaining <= 0 -> "Tout est coché"
    else -> plural(remaining, "restant")
}

/** Corps du widget sans article à afficher (le compteur dit déjà « Liste vide » / « Tout est coché »). */
fun emptyListMessage(total: Int): String =
    if (total <= 0) "Touche ici pour ajouter des articles" else "Rien d’autre à acheter"

/** Articles non affichés faute de place (au-delà de [WIDGET_MAX_ITEMS]) : « + 3 autres dans l'appli ». */
fun hiddenLabel(remaining: Int, shown: Int): String? {
    val hidden = remaining - shown
    if (hidden <= 0) return null
    return "+ ${plural(hidden, "autre")} dans l’appli"
}

/**
 * Identifiant stable (Long) d'une ligne de LazyColumn, à partir de l'id (UUID) de l'article.
 * Toujours >= 0 : Glance refuse les ids < -2^62 (réservés) et plante tout le widget
 * (« Impossible d'afficher le contenu »). Les lignes spéciales utilisent des ids négatifs proches de 0.
 */
fun stableItemId(id: String): Long {
    val raw = try {
        val uuid = UUID.fromString(id)
        uuid.mostSignificantBits xor uuid.leastSignificantBits
    } catch (_: IllegalArgumentException) {
        id.hashCode().toLong()
    }
    return raw and Long.MAX_VALUE
}
