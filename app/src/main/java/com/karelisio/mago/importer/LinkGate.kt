package com.karelisio.mago.importer

import java.security.MessageDigest

// Deep links d'import déjà traités, mémorisés d'un lancement à l'autre (port
// de `handledLinks.ts` de l'ancienne appli web). Android recrée l'activité avec son intent
// d'origine après la mort du processus : sans cette mémoire, un import déjà
// appliqué l'était une seconde fois (doublons, quantités additionnées deux
// fois).

const val MAX_HANDLED_LINKS = 50

/** Même URL livrée deux fois coup sur coup (onCreate puis onNewIntent, double appui). */
const val LINK_DUPLICATE_WINDOW_MS = 3_000L

/**
 * Seul un lien livré au lancement peut être un rejeu ; un lien reçu ensuite
 * (onNewIntent, appli déjà ouverte) est toujours une nouvelle action : on ne
 * l'ignore pas, même identique à un lien déjà traité.
 */
const val LINK_STARTUP_WINDOW_MS = 5_000L

/** Empreintes des liens traités (plus récente en tête). */
interface HandledLinkStore {
    fun handledLinkKeys(): List<String>
    fun saveHandledLinkKeys(keys: List<String>)
}

/** Empreinte courte (SHA-256 tronqué) : inutile de stocker l'URL, qui peut peser des centaines de Ko. */
fun linkKey(url: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(it) }
}

/** Plus récent en tête, sans doublon, [max] au plus. */
fun addHandledKey(keys: List<String>, key: String, max: Int = MAX_HANDLED_LINKS): List<String> =
    (listOf(key) + keys.filter { it != key }).take(max)

/**
 * Filtre des deep links d'import, créé au démarrage du processus :
 * [shouldIgnore] = true pour un doublon immédiat de la même URL, ou pour le
 * rejeu au lancement d'un lien déjà traité.
 */
class LinkGate(private val store: HandledLinkStore, private val now: () -> Long = System::currentTimeMillis) {
    private val startedAt = now()
    private var last: Pair<String, Long>? = null

    @Synchronized
    fun shouldIgnore(url: String, fromLaunch: Boolean): Boolean {
        val at = now()
        val previous = last
        if (previous != null && previous.first == url && at - previous.second < LINK_DUPLICATE_WINDOW_MS) return true
        last = url to at
        if (!fromLaunch && at - startedAt >= LINK_STARTUP_WINDOW_MS) return false
        return try {
            linkKey(url) in store.handledLinkKeys()
        } catch (_: Exception) {
            false
        }
    }

    /** Import traité (appliqué, annulé ou refusé) : ne sera plus rejoué au lancement. */
    @Synchronized
    fun remember(key: String) {
        try {
            store.saveHandledLinkKeys(addHandledKey(store.handledLinkKeys(), key))
        } catch (_: Exception) {
            // Mémoire best-effort : au pire, un rejeu au lancement repropose l'écran.
        }
    }
}
