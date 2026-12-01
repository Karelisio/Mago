package com.karelisio.mago.ui.list

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.repo.itemComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Article tout juste (dé)coché gardé à sa place, rang dans la liste paresseuse. */
class CheckSettleTest {
    private fun item(id: String, name: String, category: String? = null, completed: Boolean = false) = ItemEntity(
        id = id, listId = "l", name = name, category = category, completed = completed,
        addedBy = "m", lastModifiedBy = "m", createdAt = "t", updatedAt = "t"
    )

    @Test
    fun firstToggleHoldsTheDisplayedPosition() {
        assertEquals(mapOf("a" to false), holdOnToggle(emptyMap(), "a", displayedCompleted = false))
        assertEquals(mapOf("a" to true, "b" to false), holdOnToggle(mapOf("a" to true), "b", displayedCompleted = false))
    }

    @Test
    fun quickSecondToggleKeepsTheOriginalPosition() {
        // Cocher puis décocher vite : l'article reste là où il était affiché.
        val afterCheck = holdOnToggle(emptyMap(), "a", displayedCompleted = false)
        val afterUncheck = holdOnToggle(afterCheck, "a", displayedCompleted = true)
        assertEquals(mapOf("a" to false), afterUncheck)
    }

    @Test
    fun heldItemStaysInItsGroupButIsNoLongerRemaining() {
        val items = listOf(
            item("1", "Lait", "Crèmerie", completed = true), // vient d'être coché, gardé en place
            item("2", "Pommes", "Fruits"),
            item("3", "Sel", completed = true)
        ).sortedWith(itemComparator())
        val content = groupItems(items, held = mapOf("1" to false))
        assertEquals(listOf("1"), content.groups.first { it.category == "Crèmerie" }.items.map { it.id })
        assertTrue(content.groups.first { it.category == "Crèmerie" }.items.single().completed)
        assertEquals(listOf("3"), content.checked.map { it.id })
        assertEquals(1, content.remaining)
    }

    @Test
    fun heldUncheckedItemStaysInCheckedSection() {
        val items = listOf(item("1", "Lait"), item("2", "Sel", completed = true))
        val content = groupItems(items, held = mapOf("1" to true))
        assertEquals(listOf("1", "2"), content.checked.map { it.id })
        assertTrue(content.groups.isEmpty())
        assertEquals(1, content.remaining)
    }

    @Test
    fun withoutHoldsGroupingIsUnchanged() {
        val items = listOf(item("1", "Lait", "Crèmerie"), item("2", "Sel", completed = true)).sortedWith(itemComparator())
        assertEquals(groupItems(items), groupItems(items, held = emptyMap()))
        assertEquals(groupItems(items), groupItems(items, held = mapOf("disparu" to true)))
    }

    @Test
    fun flatIndexCountsHeaders() {
        val items = listOf(
            item("a", "Bananes", "Fruits"),
            item("b", "Pommes", "Fruits"),
            item("c", "Éponge"),
            item("d", "Sel", completed = true),
            item("e", "Thé", completed = true)
        ).sortedWith(itemComparator())
        val content = groupItems(items)
        // [Fruits] a b [Sans catégorie] c [Cochés] d e
        assertEquals(1, flatIndexOf(content, "a", checkedExpanded = true))
        assertEquals(2, flatIndexOf(content, "b", checkedExpanded = true))
        assertEquals(4, flatIndexOf(content, "c", checkedExpanded = true))
        assertEquals(6, flatIndexOf(content, "d", checkedExpanded = true))
        assertEquals(7, flatIndexOf(content, "e", checkedExpanded = true))
        assertEquals(-1, flatIndexOf(content, "d", checkedExpanded = false))
        assertEquals(-1, flatIndexOf(content, "inconnu", checkedExpanded = true))
    }
}
