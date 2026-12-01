package com.karelisio.mago.data.repo

import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import java.math.BigDecimal
import java.text.Collator
import java.util.Locale

// Règles pures (sans Android) reprises de l'appli web : quantités
// (quantity.ts), tris (localStore.ts, Lists.tsx), doublons de catégories
// (useCategories.ts).

/** Mêmes bornes que l'import externe. */
const val MAX_QUANTITY = 100_000.0

private val QUANTITY_REGEX = Regex("^(\\d+(\\.\\d*)?|\\.\\d+)$")

/** Résultat de [parseQuantity] : [Valid] (valeur null = pas de quantité) ou [Invalid]. */
sealed interface QuantityInput {
    data class Valid(val value: Double?) : QuantityInput
    data object Invalid : QuantityInput
}

/**
 * Quantité saisie à la main : virgule (clavier français) ou point ; vide =
 * pas de quantité ; > 0 et ≤ [MAX_QUANTITY].
 */
fun parseQuantity(input: String): QuantityInput {
    val text = input.trim()
    if (text.isEmpty()) return QuantityInput.Valid(null)
    val normalized = text.replaceFirst(',', '.')
    if (!QUANTITY_REGEX.matches(normalized)) return QuantityInput.Invalid
    val value = normalized.toDoubleOrNull() ?: return QuantityInput.Invalid
    if (!value.isFinite() || value <= 0.0 || value > MAX_QUANTITY) return QuantityInput.Invalid
    return QuantityInput.Valid(value)
}

/** Affichage / pré-remplissage à la française (1.5 → « 1,5 », 3.0 → « 3 »), relu tel quel par [parseQuantity]. */
fun formatQuantity(qty: Double?): String {
    if (qty == null) return ""
    if (!qty.isFinite()) return qty.toString()
    return BigDecimal(qty.toString()).stripTrailingZeros().toPlainString().replace('.', ',')
}

/** Comparaison française insensible à la casse et aux accents (`Intl.Collator('fr', {sensitivity: 'base'})`). */
fun frenchCollator(): Collator = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }

/** Tri des articles (app et aperçu du widget) : catégorie (sans catégorie en dernier), puis nom. */
fun itemComparator(collator: Collator = frenchCollator()): Comparator<ItemEntity> = Comparator { a, b ->
    val ca = a.category
    val cb = b.category
    if (ca != cb) {
        if (ca == null) return@Comparator 1
        if (cb == null) return@Comparator -1
        val byCategory = collator.compare(ca, cb)
        if (byCategory != 0) return@Comparator byCategory
    }
    collator.compare(a.name, b.name)
}

/** Catégories triées par nom (Collator fr). */
fun sortCategories(categories: List<Category>, collator: Collator = frenchCollator()): List<Category> =
    categories.sortedWith { a, b -> collator.compare(a.name, b.name) }

/** Une section de l'écran des listes : un type (« » = sans type) et ses listes triées par position. */
data class ListSection(val type: String, val lists: List<ListEntity>) {
    val isUntyped: Boolean get() = type.isEmpty()
}

/**
 * Listes groupées par type (une section par valeur exacte de `type`),
 * sections triées (Collator fr) avec « Sans type » (type "") en dernier,
 * listes triées par `position` (puis `created_at`).
 */
fun groupListsByType(lists: List<ListEntity>, collator: Collator = frenchCollator()): List<ListSection> =
    lists.groupBy { it.type }
        .map { (type, members) ->
            ListSection(type, members.sortedWith(compareBy<ListEntity>({ it.position }, { it.createdAt }, { it.id })))
        }
        .sortedWith { a, b ->
            when {
                a.type == b.type -> 0
                a.type.isEmpty() -> 1
                b.type.isEmpty() -> -1
                else -> collator.compare(a.type, b.type).takeIf { it != 0 } ?: a.type.compareTo(b.type)
            }
        }

/** Doublon de catégorie : même nom, casse et accents ignorés. */
fun isDuplicateCategory(name: String, existing: List<Category>, collator: Collator = frenchCollator()): Boolean =
    existing.any { collator.compare(it.name, name.trim()) == 0 }
