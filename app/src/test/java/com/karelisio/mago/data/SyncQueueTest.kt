package com.karelisio.mago.data

import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.RowKey
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.sync.SyncQueue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncQueueTest {
    private val storage = InMemoryQueueStorage()
    private val queue = SyncQueue(storage, DirectTransactions)

    private fun nameOf(json: String) =
        MagoJson.decodeFromString(JsonObject.serializer(), json)["name"]!!.jsonPrimitive.content

    @Test
    fun replacingAnEntryKeepsItsPlaceInTheQueue() = runTest {
        val first = queue.enqueue(SyncTable.LISTS, listRow("l1", name = "Courses"))
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        queue.enqueue(SyncTable.ITEMS, itemRow("i2"))
        val renamed = queue.enqueue(SyncTable.LISTS, listRow("l1", name = "Courses du samedi"))

        val entries = queue.first(10)
        assertEquals(listOf("l1", "i1", "i2"), entries.map { it.rowId })
        assertEquals(first.seq, renamed.seq)
        assertEquals("Courses du samedi", nameOf(entries[0].rowJson))
        assertEquals(3, queue.count())
    }

    @Test
    fun eachEnqueueGetsANewVersion() = runTest {
        val a = queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        val b = queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        val c = queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        assertEquals(3, setOf(a.version, b.version, c.version).size)
        assertEquals(c.version, storage.all.single().version)
    }

    @Test
    fun removeIfUnchangedKeepsANewerVersion() = runTest {
        val sent = queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        val newer = queue.enqueue(SyncTable.ITEMS, itemRow("i1", name = "Lait demi-écrémé"))
        assertNotEquals(sent.version, newer.version)

        assertFalse(queue.removeIfUnchanged("items", "i1", sent.version))
        assertEquals(1, queue.count())

        assertTrue(queue.removeIfUnchanged("items", "i1", newer.version))
        assertEquals(0, queue.count())
    }

    @Test
    fun patchFlagFollowsTheLatestVersion() = runTest {
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"), patch = true)
        assertTrue(storage.all.single().patch)
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        assertFalse(storage.all.single().patch)
    }

    @Test
    fun pendingKeysAndClear() = runTest {
        queue.enqueue(SyncTable.LISTS, listRow("l1"))
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        assertEquals(setOf(RowKey(SyncTable.LISTS, "l1"), RowKey(SyncTable.ITEMS, "i1")), queue.pendingKeys())
        queue.clear()
        assertEquals(0, queue.count())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rowWithoutIdIsRefused() = runTest {
        queue.enqueue(SyncTable.ITEMS, JsonObject(emptyMap()))
    }
}
