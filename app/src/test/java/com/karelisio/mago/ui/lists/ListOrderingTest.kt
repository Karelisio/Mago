package com.karelisio.mago.ui.lists

import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.repo.ListSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ListOrderingTest {
    private fun list(id: String, type: String = "Courses") =
        ListEntity(id = id, name = id, type = type, ownerId = "m", createdAt = "t", updatedAt = "t")

    private val sections = listOf(
        ListSection("Courses", listOf(list("a"), list("b"), list("c"))),
        ListSection("", listOf(list("z", "")))
    )

    @Test
    fun moveIdReorders() {
        assertEquals(listOf("b", "c", "a"), moveId(listOf("a", "b", "c"), "a", "c"))
        assertEquals(listOf("c", "a", "b"), moveId(listOf("a", "b", "c"), "c", "a"))
        assertEquals(listOf("a", "b"), moveId(listOf("a", "b"), "a", "x"))
    }

    @Test
    fun applyOrderOnlyTouchesItsSection() {
        val result = applyOrder(sections, DragOrder("Courses", listOf("c", "a", "b")))
        assertEquals(listOf("c", "a", "b"), result[0].lists.map { it.id })
        assertSame(sections[1], result[1])
        assertSame(sections, applyOrder(sections, null))
    }

    @Test
    fun applyOrderKeepsNewAndDropsGoneLists() {
        val result = applyOrder(sections, DragOrder("Courses", listOf("b", "gone", "a")))
        assertEquals(listOf("b", "a", "c"), result[0].lists.map { it.id })
    }

    @Test
    fun orderAppliedDetection() {
        assertTrue(isOrderApplied(sections, DragOrder("Courses", listOf("a", "b", "c"))))
        assertFalse(isOrderApplied(sections, DragOrder("Courses", listOf("b", "a", "c"))))
        assertFalse(isOrderApplied(sections, DragOrder("Inconnu", listOf("a"))))
    }

    @Test
    fun remainingLabels() {
        assertEquals("Rien à acheter", remainingLabel(0))
        assertEquals("1 article à acheter", remainingLabel(1))
        assertEquals("12 articles à acheter", remainingLabel(12))
        assertEquals("article à acheter", remainingSuffix(1))
        assertEquals("articles à acheter", remainingSuffix(3))
    }
}
