package com.karelisio.mago.data

import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.isoTimestamp
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.data.repo.QuantityInput
import com.karelisio.mago.data.repo.formatQuantity
import com.karelisio.mago.data.repo.groupListsByType
import com.karelisio.mago.data.repo.isDuplicateCategory
import com.karelisio.mago.data.repo.itemComparator
import com.karelisio.mago.data.repo.parseQuantity
import com.karelisio.mago.data.repo.sortCategories
import java.time.Instant
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test
    fun parseQuantityAcceptsFrenchAndDotDecimals() {
        assertEquals(QuantityInput.Valid(1.5), parseQuantity("1,5"))
        assertEquals(QuantityInput.Valid(1.5), parseQuantity(" 1.5 "))
        assertEquals(QuantityInput.Valid(0.5), parseQuantity(",5"))
        assertEquals(QuantityInput.Valid(2.0), parseQuantity("2,"))
        assertEquals(QuantityInput.Valid(100_000.0), parseQuantity("100000"))
        assertEquals(QuantityInput.Valid(null), parseQuantity(""))
        assertEquals(QuantityInput.Valid(null), parseQuantity("   "))
    }

    @Test
    fun parseQuantityRefusesInvalidValues() {
        for (input in listOf("0", "0,0", "abc", "-1", "1,5,2", "1.5.2", "100001", "1e3", ",", "Infinity", "NaN")) {
            assertEquals(input, QuantityInput.Invalid, parseQuantity(input))
        }
    }

    @Test
    fun formatQuantityIsFrenchAndRoundTrips() {
        assertEquals("", formatQuantity(null))
        assertEquals("1,5", formatQuantity(1.5))
        assertEquals("3", formatQuantity(3.0))
        assertEquals("100000", formatQuantity(100_000.0))
        assertEquals("0,25", formatQuantity(0.25))
        for (value in listOf(1.5, 3.0, 0.25, 12.75)) {
            assertEquals(QuantityInput.Valid(value), parseQuantity(formatQuantity(value)))
        }
    }

    private fun item(name: String, category: String?) = ItemEntity(
        id = name, listId = "l1", name = name, category = category,
        addedBy = "m", lastModifiedBy = "m", createdAt = "t", updatedAt = "t"
    )

    @Test
    fun itemsSortByCategoryThenNameWithUncategorizedLast() {
        val items = listOf(
            item("pommes", null),
            item("Yaourt", "Frais"),
            item("beurre", "frais"),
            item("Éponge", "Entretien"),
            item("eau", "Boissons"),
            item("abricots", null)
        )
        assertEquals(
            listOf("eau", "Éponge", "beurre", "Yaourt", "abricots", "pommes"),
            items.sortedWith(itemComparator()).map { it.name }
        )
    }

    private fun list(id: String, type: String, position: Int, createdAt: String = "2026-01-01") = ListEntity(
        id = id, name = id, type = type, position = position, ownerId = "m",
        createdAt = createdAt, updatedAt = createdAt
    )

    @Test
    fun listsAreGroupedByTypeWithUntypedLast() {
        val sections = groupListsByType(
            listOf(
                list("a", "", 0),
                list("b", "Courses", 2),
                list("c", "Bricolage", 0),
                list("d", "Courses", 0),
                list("e", "Épicerie", 0),
                list("f", "Courses", 1),
                list("g", "", 1)
            )
        )
        assertEquals(listOf("Bricolage", "Courses", "Épicerie", ""), sections.map { it.type })
        assertEquals(listOf("d", "f", "b"), sections[1].lists.map { it.id })
        assertEquals(listOf("a", "g"), sections.last().lists.map { it.id })
        assertTrue(sections.last().isUntyped)
    }

    private fun category(name: String) = Category(name, name, "m", "t", "t")

    @Test
    fun duplicateCategoryIgnoresCaseAndAccents() {
        val existing = listOf(category("Légumes"), category("Fruits"))
        assertTrue(isDuplicateCategory("legumes", existing))
        assertTrue(isDuplicateCategory("  FRUITS ", existing))
        assertFalse(isDuplicateCategory("Laitages", existing))
        assertEquals(
            listOf("Épicerie", "Fruits", "Légumes"),
            sortCategories(existing + category("Épicerie")).map { it.name }
        )
    }

    @Test
    fun pairCodeMustHaveSixDigits() {
        assertEquals("123456", SessionStore.normalizePairCode(" 123456 "))
        assertNull(SessionStore.normalizePairCode("12345"))
        assertNull(SessionStore.normalizePairCode("1234567"))
        assertNull(SessionStore.normalizePairCode("12a456"))
    }

    @Test
    fun timestampsMatchJavascriptToIsoString() {
        assertEquals("2026-03-04T05:06:07.000Z", isoTimestamp(Instant.parse("2026-03-04T05:06:07Z")))
        assertEquals("2026-03-04T05:06:07.120Z", isoTimestamp(Instant.parse("2026-03-04T05:06:07.12Z")))
        assertEquals("2026-03-04T05:06:07.123Z", isoTimestamp(Instant.parse("2026-03-04T05:06:07.123999Z")))
    }

    @Test
    fun entitiesSerializeWithAllColumns() {
        val json = MagoJson.encodeToJsonElement(ListEntity.serializer(), list("l1", "", 3)).jsonObject
        assertEquals(
            setOf("id", "name", "type", "position", "is_private", "owner_id", "created_at", "updated_at", "deleted_at"),
            json.keys
        )
        assertEquals(JsonNull, json["deleted_at"])
        assertEquals("false", json["is_private"]!!.jsonPrimitive.content)
        assertEquals("", json["type"]!!.jsonPrimitive.content)
    }
}
