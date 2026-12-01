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

/**
 * Contenu de l'écran d'une liste : groupes non cochés puis section « Cochés ».
 * [remaining] compte les articles réellement non cochés (un article tout juste
 * coché mais encore affiché à sa place n'y est plus).
 */
data class ListContent(
    val groups: List<ItemGroup>,
    val checked: List<ItemEntity>,
    val remaining: Int = groups.sumOf { it.items.size }
) {
    val isEmpty: Boolean get() = groups.isEmpty() && checked.isEmpty()
}

/**
 * Regroupe des articles DÉJÀ triés par `itemComparator` : un groupe par valeur
 * exacte de catégorie (vide = sans catégorie), dans l'ordre d'apparition — donc
 * catégories triées et « Sans catégorie » en dernier — puis les cochés à part.
 * Une catégorie vide ("", reçue du serveur) compte comme « sans catégorie » ;
 * ce groupe est retrié par nom (le comparateur range "" avant les autres).
 */
fun groupItems(
    sortedItems: List<ItemEntity>,
    collator: Collator = frenchCollator(),
    held: Map<String, Boolean> = emptyMap()
): ListContent {
    val (checked, unchecked) = sortedItems.partition { held[it.id] ?: it.completed }
    val groups = unchecked
        .groupBy { it.category?.takeIf { c -> c.isNotBlank() } }
        .map { (category, items) -> ItemGroup(category, items) }
    val (named, uncategorized) = groups.partition { it.category != null }
    val noCategory = uncategorized.map { group ->
        group.copy(items = group.items.sortedWith { a, b -> collator.compare(a.name, b.name) })
    }
    return ListContent(named + noCategory, checked, remaining = sortedItems.count { !it.completed })
}

/**
 * Article qu'on vient de cocher ou décocher : il reste affiché à sa place
 * (coche tracée, nom barré) pendant un court délai avant de rejoindre sa
 * section. [held] associe à l'id la section où l'article reste affiché
 * (`true` = « Cochés »). Un nouvel appui pendant ce délai garde la place
 * d'origine (cocher puis décocher vite : l'article ne bouge pas).
 */
fun holdOnToggle(held: Map<String, Boolean>, itemId: String, displayedCompleted: Boolean): Map<String, Boolean> =
    if (itemId in held) held else held + (itemId to displayedCompleted)

/**
 * Rang de l'article [itemId] dans la liste paresseuse de l'écran (en-têtes
 * compris, même structure que `ListScreen`) ; -1 s'il n'y est pas (absent,
 * ou section « Cochés » repliée).
 */
fun flatIndexOf(content: ListContent, itemId: String, checkedExpanded: Boolean): Int {
    var index = 0
    for (group in content.groups) {
        index++ // en-tête
        val i = group.items.indexOfFirst { it.id == itemId }
        if (i >= 0) return index + i
        index += group.items.size
    }
    if (content.checked.isEmpty() || !checkedExpanded) return -1
    index++ // en-tête « Cochés »
    val i = content.checked.indexOfFirst { it.id == itemId }
    return if (i >= 0) index + i else -1
}
