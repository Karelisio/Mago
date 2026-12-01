package com.karelisio.mago.data

import com.karelisio.mago.data.api.ApiException
import com.karelisio.mago.data.api.SyncApi
import com.karelisio.mago.data.api.SyncChange
import com.karelisio.mago.data.api.SyncRequest
import com.karelisio.mago.data.api.SyncResponse
import com.karelisio.mago.data.api.TableRows
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.sync.SyncEngine
import com.karelisio.mago.data.sync.SyncQueue
import com.karelisio.mago.data.sync.SyncStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {
    private val storage = InMemoryQueueStorage()
    private val queue = SyncQueue(storage, DirectTransactions)
    private val store = FakeSyncStore()
    private val requests = mutableListOf<SyncRequest>()
    private var token: String? = "jeton"

    /** Réponse calculée par le test pour chaque requête. */
    private var respond: suspend (SyncRequest) -> SyncResponse = { req ->
        SyncResponse(results = req.changes.map { "ok" }, cursor = 1)
    }

    private val api = SyncApi { req ->
        requests += req
        respond(req)
    }

    private fun engine(scope: CoroutineScope) =
        SyncEngine(queue, store, api, scope, sessionKey = { token })

    private fun TestScope.newEngine() = engine(backgroundScope)

    @Test
    fun okAndStaleEntriesLeaveTheQueueAndCursorAdvances() = runTest {
        store.cursorValue = 7
        queue.enqueue(SyncTable.LISTS, listRow("l1"))
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        respond = { SyncResponse(results = listOf("ok", "stale"), cursor = 12) }

        newEngine().flush()

        val req = requests.single()
        assertEquals(7L, req.since)
        assertEquals(listOf("l1", "i1"), req.changes.map { it.row["id"]!!.jsonPrimitive.content })
        assertEquals(listOf("lists", "items"), req.changes.map { it.table })
        assertEquals(0, queue.count())
        assertEquals(12L, store.cursorValue)
        assertTrue(store.errors.isEmpty())
    }

    @Test
    fun rejectedWithoutConflictDropsTheLocalRowAndLogs() = runTest {
        store.rows.getValue(SyncTable.ITEMS)["i1"] = itemRow("i1")
        store.rows.getValue(SyncTable.ITEMS)["i2"] = itemRow("i2")
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        queue.enqueue(SyncTable.ITEMS, itemRow("i2"), patch = true)
        respond = {
            SyncResponse(results = listOf("rejected", "missing"), reasons = listOf("liste inconnue", null), cursor = 3)
        }

        newEngine().flush()

        assertTrue(requests.single().changes[1].patch)
        assertTrue(store.rows.getValue(SyncTable.ITEMS).isEmpty())
        assertEquals(
            listOf(
                Triple("items", "i1", "Refusée par le serveur : liste inconnue"),
                Triple("items", "i2", "Refusée par le serveur : ligne absente du serveur")
            ),
            store.errors
        )
        assertEquals(0, queue.count())
    }

    @Test
    fun rejectedWithConflictAppliesTheServerRow() = runTest {
        store.rows.getValue(SyncTable.LISTS)["l1"] = listRow("l1").with("deleted_at", "2026-02-01T00:00:00.000Z")
        queue.enqueue(SyncTable.LISTS, listRow("l1").with("deleted_at", "2026-02-01T00:00:00.000Z"))
        val serverRow = listRow("l1", name = "Courses")
        respond = {
            SyncResponse(
                results = listOf("rejected"),
                reasons = listOf(null),
                conflicts = TableRows(lists = listOf(serverRow)),
                cursor = 4
            )
        }

        newEngine().flush()

        assertEquals(serverRow, store.rows.getValue(SyncTable.LISTS)["l1"])
        assertEquals("Refusée par le serveur : refusée", store.errors.single().third)
    }

    @Test
    fun serverRowIsIgnoredWhileANewerLocalWriteIsQueued() = runTest {
        queue.enqueue(SyncTable.ITEMS, itemRow("i1", name = "Lait"))
        val local = itemRow("i1", name = "Lait d'avoine")
        store.rows.getValue(SyncTable.ITEMS)["i1"] = local
        respond = {
            // Modification locale pendant la requête : nouvelle version en file.
            queue.enqueue(SyncTable.ITEMS, local)
            SyncResponse(
                results = listOf("ok"),
                rows = TableRows(items = listOf(itemRow("i1", name = "Lait"), itemRow("i9"))),
                cursor = 5
            )
        }

        val engine = newEngine()
        engine.flush()

        assertEquals(local, store.rows.getValue(SyncTable.ITEMS)["i1"])
        assertTrue(store.rows.getValue(SyncTable.ITEMS).containsKey("i9"))
        // La nouvelle version reste en file (pas de sync supplémentaire demandée ici).
        assertEquals(1, queue.count())
        assertEquals(5L, store.cursorValue)
    }

    @Test
    fun loopsWhenMoreThanOneBatchIsQueued() = runTest {
        repeat(150) { queue.enqueue(SyncTable.ITEMS, itemRow("i$it")) }
        var cursor = 0L
        respond = { req -> SyncResponse(results = req.changes.map { "ok" }, cursor = ++cursor * 10) }

        newEngine().flush()

        assertEquals(listOf(100, 50), requests.map { it.changes.size })
        assertEquals(listOf(0L, 10L), requests.map { it.since })
        assertEquals("i0", requests[0].changes.first().row["id"]!!.jsonPrimitive.content)
        assertEquals("i100", requests[1].changes.first().row["id"]!!.jsonPrimitive.content)
        assertEquals(0, queue.count())
        assertEquals(20L, store.cursorValue)
    }

    @Test
    fun networkErrorMarksOfflineAndKeepsTheQueue() = runTest {
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        respond = { throw ApiException(0, "timeout") }
        val engine = newEngine()

        engine.flush()

        assertTrue(engine.unreachable.value)
        assertEquals(SyncStatus.OFFLINE, SyncEngine.status(engine.unreachable.value, queue.count()))
        assertEquals(1, queue.count())

        respond = { req -> SyncResponse(results = req.changes.map { "ok" }, cursor = 1) }
        engine.flush()
        assertFalse(engine.unreachable.value)
        assertEquals(SyncStatus.SYNCED, SyncEngine.status(engine.unreachable.value, queue.count()))
    }

    @Test
    fun serverErrorStopsWithoutTouchingAnything() = runTest {
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        respond = { throw ApiException(500, "Erreur interne") }
        val engine = newEngine()

        engine.flush()

        assertFalse(engine.unreachable.value)
        assertEquals(1, queue.count())
        assertEquals(SyncStatus.PENDING, SyncEngine.status(engine.unreachable.value, queue.count()))
        assertEquals(0L, store.cursorValue)
    }

    @Test
    fun nothingIsSentWithoutSession() = runTest {
        token = null
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        newEngine().flush()
        assertTrue(requests.isEmpty())
    }

    @Test
    fun responseIsDroppedWhenTheSessionChangedMeanwhile() = runTest {
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        respond = { req ->
            token = null // Quitter le foyer pendant la requête.
            SyncResponse(results = req.changes.map { "ok" }, rows = TableRows(items = listOf(itemRow("i7"))), cursor = 9)
        }
        newEngine().flush()
        assertTrue(store.rows.getValue(SyncTable.ITEMS).isEmpty())
        assertEquals(0L, store.cursorValue)
    }

    @Test
    fun concurrentFlushJoinsTheRunningSyncAndRunsAgain() = runTest {
        val gate = CompletableDeferred<Unit>()
        respond = { req ->
            if (requests.size == 1) gate.await()
            SyncResponse(results = req.changes.map { "ok" }, cursor = requests.size.toLong())
        }
        val engine = newEngine()

        val first = launch { engine.flush() }
        runCurrent()
        // Écriture pendant la sync : le second flush rejoint la sync en cours.
        queue.enqueue(SyncTable.ITEMS, itemRow("i1"))
        val second = launch { engine.flush() }
        runCurrent()
        assertEquals(1, requests.size)

        gate.complete(Unit)
        first.join()
        second.join()

        assertEquals(2, requests.size)
        assertEquals(1, requests[1].changes.size)
        assertEquals(0, queue.count())

        // Une fois terminée, un nouveau flush relance bien une sync.
        engine.flush()
        assertEquals(3, requests.size)
    }

    @Test
    fun syncRequestSerializesLikeTheWebApp() {
        val req = SyncRequest(since = 3, changes = listOf(SyncChange("items", itemRow("i1"))))
        val json = MagoJson.encodeToString(SyncRequest.serializer(), req)
        assertTrue(json.startsWith("{\"since\":3,\"changes\":[{\"table\":\"items\",\"row\":{\"id\":\"i1\""))
        assertTrue(json.endsWith("\"patch\":false}]}"))
    }

    @Test
    fun syncResponseParsesServerPayload() {
        val payload = """
            {"results":["ok","rejected"],"reasons":[null,"liste privée"],
             "rows":{"lists":[],"items":[{"id":"i1","list_id":"l1","name":"Pain","qty":2,"unit":null,
               "category":null,"note":null,"recipe_title":null,"completed":true,"added_by":"m1",
               "last_modified_by":"m2","created_at":"2026-01-01T00:00:00.000Z",
               "updated_at":"2026-01-01T00:00:00.000Z","deleted_at":null}],
               "list_categories":[],"item_categories":[]},
             "conflicts":{"lists":[],"items":[],"list_categories":[],"item_categories":[]},
             "cursor":42}
        """.trimIndent()
        val res = MagoJson.decodeFromString(SyncResponse.serializer(), payload)
        assertEquals(listOf("ok", "rejected"), res.results)
        assertEquals(listOf(null, "liste privée"), res.reasons)
        assertEquals(42L, res.cursor)
        val item = MagoJson.decodeFromJsonElement(
            ItemEntity.serializer(),
            res.rows.items.single()
        )
        assertEquals(2.0, item.qty!!, 0.0)
        assertTrue(item.completed)
    }
}
