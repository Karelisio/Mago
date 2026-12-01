package com.karelisio.mago.data

import com.karelisio.mago.data.legacy.parseLegacyDevice
import com.karelisio.mago.data.legacy.parseLegacyQueue
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.prefs.Session
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyCapacitorDataTest {
    @Test
    fun parsesValidEntriesInOrderAndSkipsInvalidOnes() {
        val raw = """
            [
              {"table":"lists","row":{"id":"l1","name":"Courses","updated_at":"2026-01-01T00:00:00.000Z"},
               "enqueuedAt":"2026-01-01T00:00:00.000Z","version":"v1"},
              {"table":"items","row":{"id":"i1","list_id":"l1","completed":true,
               "last_modified_by":"m1","updated_at":"2026-01-02T00:00:00.000Z"},
               "enqueuedAt":"2026-01-02T00:00:00.000Z","patch":true,"attempts":2},
              {"table":"profiles","row":{"id":"x"},"enqueuedAt":"2026-01-01T00:00:00.000Z"},
              {"table":"items","row":{"name":"sans id"},"enqueuedAt":"2026-01-01T00:00:00.000Z"},
              {"table":"items","row":{"id":42},"enqueuedAt":"2026-01-01T00:00:00.000Z"},
              {"table":"items","row":"pas un objet"},
              "chaîne",
              {"table":"item_categories","row":{"id":"c1","name":"Frais"},"patch":"true"}
            ]
        """.trimIndent()

        val entries = parseLegacyQueue(raw)

        assertEquals(listOf("l1", "i1", "c1"), entries.map { it.row["id"]!!.jsonPrimitive.content })
        assertEquals(listOf(SyncTable.LISTS, SyncTable.ITEMS, SyncTable.ITEM_CATEGORIES), entries.map { it.table })
        // version absente : sans importance ; patch n'est vrai que pour un booléen JSON true.
        assertFalse(entries[0].patch)
        assertTrue(entries[1].patch)
        assertFalse(entries[2].patch)
        assertEquals("Courses", entries[0].row["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun unreadableQueueGivesNothing() {
        assertTrue(parseLegacyQueue(null).isEmpty())
        assertTrue(parseLegacyQueue("").isEmpty())
        assertTrue(parseLegacyQueue("{pas du json").isEmpty())
        assertTrue(parseLegacyQueue("{\"table\":\"items\"}").isEmpty())
    }

    @Test
    fun parsesDeviceSession() {
        assertEquals(
            Session("tok", "m1", "h1"),
            parseLegacyDevice("""{"token":"tok","member_id":"m1","household_id":"h1"}""")
        )
        assertNull(parseLegacyDevice("""{"token":"tok","member_id":"m1"}"""))
        assertNull(parseLegacyDevice("""{"token":"","member_id":"m1","household_id":"h1"}"""))
        assertNull(parseLegacyDevice("n'importe quoi"))
        assertNull(parseLegacyDevice(null))
    }
}
