package com.karelisio.mago.ui.list

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.repo.frenchCollator
import java.text.Collator

const val NO_CATEGORY_LABEL = "Sans catégorie"

/** Articles non cochés d'une catégorie (null = sans catégorie). */
data class ItemGroup(val category: String?, val items: List<ItemEntity>) {
    val title: String get() = category ?: NO_CATEGORY_LABEL
    /** Clé stable de l'en-tête dans la liste paresseuse. */
    val key: String get() = "group:" + (category ?: "")
}

/** Contenu de l'écran d'une liste : groupes non cochés puis section « Cochés ». */
data class ListContent(val groups: List<ItemGroup>, val checked: List<ItemEntity>) {
    val isEmpty: Boolean get() = groups.isEmpty() && checked.isEmpty()
    val remaining: Int get() = groups.sumOf { it.items.size }
}

/**
 * Regroupe des articles DÉJÀ triés par `itemComparator` : un groupe par valeur
 * exacte de catégorie (vide = sans catégorie), dans l'ordre d'apparition — donc
 * catégories triées et « Sans catégorie » en dernier — puis les cochés à part.
 * Une catégorie vide ("", reçue du serveur) compte comme « sans catégorie » ;
 * ce groupe est retrié par nom (le comparateur range "" avant les autres).
 */
fun groupItems(sortedItems: List<ItemEntity>, collator: Collator = frenchCollator()): ListContent {
    val (checked, unchecked) = sortedItems.partition { it.completed }
    val groups = unchecked
        .groupBy { it.category?.takeIf { c -> c.isNotBlank() } }
        .map { (category, items) -> ItemGroup(category, items) }
    val (named, uncategorized) = groups.partition { it.category != null }
    val noCategory = uncategorized.map { group ->
        group.copy(items = group.items.sortedWith { a, b -> collator.compare(a.name, b.name) })
    }
    return ListContent(named + noCategory, checked)
}
