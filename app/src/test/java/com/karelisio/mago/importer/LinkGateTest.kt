package com.karelisio.mago.importer

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stockage en mémoire des empreintes (SharedPreferences en vrai). */
class MemoryLinkStore(initial: List<String> = emptyList()) : HandledLinkStore {
    var keys: List<String> = initial
    override fun handledLinkKeys(): List<String> = keys
    override fun saveHandledLinkKeys(keys: List<String>) {
        this.keys = keys
    }
}

/** Horloge manuelle. */
class FakeClock(var now: Long = 1_000_000L) {
    fun advance(ms: Long) {
        now += ms
    }
}

class LinkGateTest {
    private val url = "mago://import?data=abc"

    @Test
    fun linkKeyIsShortStableAndDistinct() {
        assertEquals(32, linkKey(url).length)
        assertEquals(linkKey(url), linkKey(url))
        assertNotEquals(linkKey(url), linkKey("$url="))
    }

    @Test
    fun addHandledKeyPutsMostRecentFirstWithoutDuplicates() {
        assertEquals(listOf("b", "a", "c"), addHandledKey(listOf("a", "b", "c"), "b"))
        val many = (1..60).map { "k$it" }
        val result = addHandledKey(many, "new")
        assertEquals(MAX_HANDLED_LINKS, result.size)
        assertEquals("new", result.first())
        assertEquals("k49", result.last())
    }

    @Test
    fun ignoresSameUrlWithinDuplicateWindow() {
        val clock = FakeClock()
        val gate = LinkGate(MemoryLinkStore(), clock::now)
        assertFalse(gate.shouldIgnore(url, fromLaunch = true))
        clock.advance(LINK_DUPLICATE_WINDOW_MS - 1)
        assertTrue(gate.shouldIgnore(url, fromLaunch = false))
        clock.advance(LINK_DUPLICATE_WINDOW_MS)
        assertFalse(gate.shouldIgnore(url, fromLaunch = false))
        // Une autre URL n'est pas un doublon.
        assertFalse(gate.shouldIgnore("mago://import?data=def", fromLaunch = false))
    }

    @Test
    fun ignoresHandledLinkDeliveredAtLaunch() {
        val store = MemoryLinkStore(listOf(linkKey(url)))
        val gate = LinkGate(store, FakeClock()::now)
        assertTrue(gate.shouldIgnore(url, fromLaunch = true))
    }

    @Test
    fun handledLinkReceivedLaterWhileOpenIsANewRequest() {
        val clock = FakeClock()
        val gate = LinkGate(MemoryLinkStore(listOf(linkKey(url))), clock::now)
        // Dans la fenêtre de démarrage, même hors lancement : peut encore être un rejeu.
        clock.advance(LINK_STARTUP_WINDOW_MS - 1)
        assertTrue(gate.shouldIgnore(url, fromLaunch = false))
        clock.advance(LINK_DUPLICATE_WINDOW_MS + 1)
        assertFalse(gate.shouldIgnore(url, fromLaunch = false))
        // Au lancement, toujours bloqué.
        clock.advance(LINK_DUPLICATE_WINDOW_MS)
        assertTrue(gate.shouldIgnore(url, fromLaunch = true))
    }

    @Test
    fun rememberStoresKeyAndStoreFailureDoesNotBlock() {
        val store = MemoryLinkStore()
        val gate = LinkGate(store, FakeClock()::now)
        gate.remember(linkKey(url))
        assertEquals(listOf(linkKey(url)), store.keys)

        val broken = object : HandledLinkStore {
            override fun handledLinkKeys(): List<String> = throw IllegalStateException("disque")
            override fun saveHandledLinkKeys(keys: List<String>) = throw IllegalStateException("disque")
        }
        val brokenGate = LinkGate(broken, FakeClock()::now)
        assertFalse(brokenGate.shouldIgnore(url, fromLaunch = true))
        brokenGate.remember("x")
    }
}

class ImportCoordinatorTest {
    private fun importUrl(source: String, vararg names: String): String {
        val items = names.joinToString(",") { """{"name":"$it"}""" }
        return buildImportUrl("""{"version":1,"source":"$source","items":[$items]}""")
    }

    @Test
    fun ignoresNonImportUrls() {
        val coordinator = ImportCoordinator(MemoryLinkStore(), FakeClock()::now)
        assertFalse(coordinator.receive("https://example.org", fromLaunch = true))
        assertNull(coordinator.queue.value.pending)
    }

    @Test
    fun queuesImportsInOrderWithoutDuplicates() {
        val clock = FakeClock()
        val coordinator = ImportCoordinator(MemoryLinkStore(), clock::now)
        val a = importUrl("A", "Pain")
        val b = importUrl("B", "Lait")
        assertTrue(coordinator.receive(a, fromLaunch = true))
        clock.advance(10_000)
        coordinator.receive(b, fromLaunch = false)
        clock.advance(10_000)
        coordinator.receive(a, fromLaunch = false) // déjà en file : pas de doublon
        val queue = coordinator.queue.value
        assertEquals(listOf("A", "B"), queue.items.map { it.payload.source })
        assertEquals("A", queue.pending?.payload?.source)
        assertEquals(1, queue.queuedCount)
    }

    @Test
    fun clearPendingRemembersAndMovesToNext() {
        val store = MemoryLinkStore()
        val clock = FakeClock()
        val coordinator = ImportCoordinator(store, clock::now)
        val a = importUrl("A", "Pain")
        coordinator.receive(a, fromLaunch = true)
        coordinator.receive(importUrl("B", "Lait"), fromLaunch = false)
        coordinator.clearPending()
        assertEquals(listOf(linkKey(a)), store.keys)
        assertEquals("B", coordinator.queue.value.pending?.payload?.source)
        assertEquals(0, coordinator.queue.value.queuedCount)

        // Après un redémarrage, le même lien rejoué au lancement est ignoré.
        val restarted = ImportCoordinator(store, clock::now)
        restarted.receive(a, fromLaunch = true)
        assertNull(restarted.queue.value.pending)
    }

    @Test
    fun clearPendingByIdIgnoresStaleId() {
        val coordinator = ImportCoordinator(MemoryLinkStore(), FakeClock()::now)
        coordinator.receive(importUrl("A", "Pain"), fromLaunch = true)
        coordinator.clearPending(id = 999)
        assertEquals("A", coordinator.queue.value.pending?.payload?.source)
        coordinator.clearPending(id = coordinator.queue.value.pending!!.id)
        assertNull(coordinator.queue.value.pending)
    }

    @Test
    fun invalidLinkIsRememberedAndReported() = runTest {
        val store = MemoryLinkStore()
        val coordinator = ImportCoordinator(store, FakeClock()::now)
        val bad = "mago://import?data=%%%"
        assertTrue(coordinator.receive(bad, fromLaunch = true))
        assertNull(coordinator.queue.value.pending)
        assertEquals(listOf(linkKey(bad)), store.keys)
        val event = coordinator.events.first() as ImportEvent.Message
        assertEquals("Import refusé : encodage invalide (base64url attendu)", event.text)
    }

    @Test
    fun importMessages() {
        assertEquals("1 article ajouté depuis Mijote", importDoneMessage(1, "Mijote"))
        assertEquals("3 articles ajoutés depuis Mijote", importDoneMessage(3, "Mijote"))
    }
}
