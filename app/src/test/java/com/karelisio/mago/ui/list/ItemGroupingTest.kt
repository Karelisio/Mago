package com.karelisio.mago.ui.list

import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.repo.itemComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemGroupingTest {
    private fun item(id: String, name: String, category: String?, completed: Boolean = false) = ItemEntity(
        id = id, listId = "l", name = name, category = category, completed = completed,
        addedBy = "m", lastModifiedBy = "m", createdAt = "t", updatedAt = "t"
    )

    @Test
    fun groupsByCategoryWithUncategorizedLast() {
        val items = listOf(
            item("1", "Pommes", "Fruits"),
            item("2", "Éponge", null),
            item("3", "Lait", "Crèmerie"),
            item("4", "Bananes", "Fruits"),
            item("5", "Sel", ""),
            item("6", "Beurre", "Crèmerie", completed = true)
        ).sortedWith(itemComparator())
        val content = groupItems(items)
        assertEquals(listOf("Crèmerie", "Fruits", NO_CATEGORY_LABEL), content.groups.map { it.title })
        assertEquals(listOf("Bananes", "Pommes"), content.groups[1].items.map { it.name })
        assertEquals(listOf("Éponge", "Sel"), content.groups[2].items.map { it.name })
        assertEquals(listOf("6"), content.checked.map { it.id })
        assertEquals(5, content.remaining)
    }

    @Test
    fun headerKeysAreUniqueEvenForCaseVariants() {
        // « fruits » et « Fruits » sont égaux pour le Collator : groupes distincts, clés distinctes.
        val items = listOf(item("1", "A", "Fruits"), item("2", "B", "fruits"), item("3", "C", "Fruits"))
            .sortedWith(itemComparator())
        val keys = groupItems(items).groups.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(2, keys.size)
    }

    @Test
    fun emptyContent() {
        val content = groupItems(emptyList())
        assertTrue(content.isEmpty)
        assertEquals(0, content.remaining)
    }

    @Test
    fun effectiveCategoryFallsBackWhenDeleted() {
        val categories = listOf(Category("c1", "Fruits", "m", "t", "t"))
        assertEquals("Fruits", effectiveCategory("Fruits", categories))
        assertNull(effectiveCategory("Boissons", categories))
        assertNull(effectiveCategory(null, categories))
        assertNull(effectiveCategory("Fruits", emptyList()))
    }

    @Test
    fun segmentCornersFollowPosition() {
        assertEquals(20 to 20, segmentCorners(0, 1))
        assertEquals(20 to 4, segmentCorners(0, 3))
        assertEquals(4 to 4, segmentCorners(1, 3))
        assertEquals(4 to 20, segmentCorners(2, 3))
    }
}
