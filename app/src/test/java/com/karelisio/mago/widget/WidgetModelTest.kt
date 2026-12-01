package com.karelisio.mago.widget

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetModelTest {
    private fun list(id: String, createdAt: String, deletedAt: String? = null) = ListEntity(
        id = id,
        name = "Liste $id",
        ownerId = "m1",
        createdAt = createdAt,
        updatedAt = createdAt,
        deletedAt = deletedAt
    )

    private fun item(
        id: String,
        name: String,
        listId: String = "a",
        completed: Boolean = false,
        category: String? = null,
        qty: Double? = null,
        unit: String? = null,
        deletedAt: String? = null
    ) = ItemEntity(
        id = id,
        listId = listId,
        name = name,
        qty = qty,
        unit = unit,
        category = category,
        completed = completed,
        addedBy = "m1",
        lastModifiedBy = "m1",
        createdAt = "2026-01-01T00:00:00.000Z",
        updatedAt = "2026-01-01T00:00:00.000Z",
        deletedAt = deletedAt
    )

    private val older = list("b", "2026-01-01T00:00:00.000Z")
    private val newer = list("a", "2026-02-01T00:00:00.000Z")

    @Test
    fun pickWidgetListUsesValidPreference() {
        assertEquals(newer, pickWidgetList(listOf(older, newer), "a"))
    }

    @Test
    fun pickWidgetListFallsBackToOldestWhenPreferenceIsGoneOrDeleted() {
        assertEquals(older, pickWidgetList(listOf(newer, older), null))
        assertEquals(older, pickWidgetList(listOf(newer, older), "inconnue"))
        val deletedPreferred = newer.copy(deletedAt = "2026-03-01T00:00:00.000Z")
        assertEquals(older, pickWidgetList(listOf(deletedPreferred, older), "a"))
    }

    @Test
    fun pickWidgetListBreaksCreatedAtTiesById() {
        val twin = list("0", older.createdAt)
        assertEquals(twin, pickWidgetList(listOf(older, twin), null))
    }

    @Test
    fun pickWidgetListReturnsNullWithoutLiveList() {
        assertNull(pickWidgetList(emptyList(), "a"))
        assertNull(pickWidgetList(listOf(older.copy(deletedAt = "2026-03-01T00:00:00.000Z")), null))
    }

    @Test
    fun buildWidgetStateKeepsTwentyUncheckedItemsSortedLikeTheApp() {
        val items = (1..25).map { item("u$it", "Article %02d".format(it)) } +
            item("c1", "Coché", completed = true) +
            item("d1", "Supprimé", deletedAt = "2026-01-02T00:00:00.000Z") +
            item("x1", "Autre liste", listId = "z") +
            item("f1", "Zeste", category = "Fruits") +
            item("f2", "abricot", category = "fruits", qty = 1.5, unit = "kg")
        val state = buildWidgetState(newer, items)

        assertEquals(28, state.total)
        assertEquals(27, state.remaining)
        assertEquals(WIDGET_MAX_ITEMS, state.items.size)
        // Catégorie d'abord (casse ignorée), sans catégorie en dernier, puis nom.
        assertEquals(listOf("abricot", "Zeste", "Article 01"), state.items.take(3).map { it.name })
        assertEquals("1,5 kg", state.items[0].quantity)
        assertEquals("", state.items[1].quantity)
        assertEquals("Article 18", state.items.last().name)
        assertEquals("a", state.listId)
        assertEquals("Liste a", state.listName)
    }

    @Test
    fun buildWidgetStateWithAllChecked() {
        val state = buildWidgetState(newer, listOf(item("c1", "Pain", completed = true)))
        assertEquals(1, state.total)
        assertEquals(0, state.remaining)
        assertEquals(emptyList<WidgetItem>(), state.items)
    }

    @Test
    fun remainingLabelTexts() {
        assertEquals("Liste vide", remainingLabel(total = 0, remaining = 0))
        assertEquals("Tout est coché", remainingLabel(total = 3, remaining = 0))
        assertEquals("1 restant", remainingLabel(total = 3, remaining = 1))
        assertEquals("3 restants", remainingLabel(total = 3, remaining = 3))
    }

    @Test
    fun emptyAndHiddenLabels() {
        assertEquals("Touche ici pour ajouter des articles", emptyListMessage(0))
        assertEquals("Rien d’autre à acheter", emptyListMessage(2))
        assertNull(hiddenLabel(remaining = 20, shown = 20))
        assertEquals("+ 1 autre dans l’appli", hiddenLabel(remaining = 21, shown = 20))
        assertEquals("+ 5 autres dans l’appli", hiddenLabel(remaining = 25, shown = 20))
    }

    @Test
    fun stableItemIdIsStableAndDistinct() {
        val a = "6f1c1f0e-0c4b-4c55-9d5e-2b8f3f6c9a01"
        val b = "6f1c1f0e-0c4b-4c55-9d5e-2b8f3f6c9a02"
        assertEquals(stableItemId(a), stableItemId(a))
        assertNotEquals(stableItemId(a), stableItemId(b))
        assertEquals("pas-un-uuid".hashCode().toLong() and Long.MAX_VALUE, stableItemId("pas-un-uuid"))
    }

    @Test
    fun stableItemIdNeverInGlanceReservedRange() {
        repeat(5000) {
            assertTrue(stableItemId(java.util.UUID.randomUUID().toString()) >= 0)
        }
        assertTrue(stableItemId("x") >= 0)
    }

    @Test
    fun widgetDataFollowsSessionPreferenceAndItems() = runTest {
        val paired = MutableStateFlow(false)
        val preferred = MutableStateFlow<String?>(null)
        val lists = MutableStateFlow(listOf(older, newer))
        val items = MutableStateFlow(listOf(item("i1", "Pain", listId = "a"), item("i2", "Lait", listId = "b")))
        val data = WidgetData(paired, preferred, lists) { id -> items.map { all -> all.filter { it.listId == id } } }

        assertEquals(WidgetState.NotPaired, data.state.first())

        paired.value = true
        val auto = data.state.first() as WidgetState.Showing
        assertEquals("b", auto.listId)
        assertEquals(listOf("Lait"), auto.items.map { it.name })

        preferred.value = "a"
        assertEquals("a", (data.state.first() as WidgetState.Showing).listId)

        lists.value = emptyList()
        assertEquals(WidgetState.NoList, data.state.first())

        // Départ du foyer : session effacée, Room vidé.
        paired.value = false
        assertEquals(WidgetState.NotPaired, data.state.first())
    }
}
