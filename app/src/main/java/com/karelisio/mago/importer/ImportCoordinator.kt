package com.karelisio.mago.importer

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/** Import reçu, en attente de traitement ; [key] = empreinte de l'URL, mémorisée une fois traité. */
data class PendingImport(val id: Long, val key: String, val payload: ImportPayload)

/** File des imports reçus : [pending] = celui à traiter maintenant, [queuedCount] = ceux qui attendent derrière. */
data class ImportQueue(val items: List<PendingImport> = emptyList()) {
    val pending: PendingImport? get() = items.firstOrNull()
    val queuedCount: Int get() = (items.size - 1).coerceAtLeast(0)
}

/** Effets à jouer par l'interface (navigation, snackbars). */
sealed interface ImportEvent {
    data class Message(val text: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null) : ImportEvent
    data class OpenList(val listId: String) : ImportEvent
    data object OpenHome : ImportEvent
}

/**
 * Réception des deep links d'import (port de ImportContext.tsx), au niveau de
 * l'appli : un import reçu avant l'appairage attend dans la file, un import
 * arrivé pendant qu'un autre est affiché ou appliqué attend son tour (FIFO,
 * sans doublon de même empreinte).
 */
class ImportCoordinator(store: HandledLinkStore, now: () -> Long = System::currentTimeMillis) {
    private val gate = LinkGate(store, now)
    private var seq = 0L

    private val _queue = MutableStateFlow(ImportQueue())
    val queue: StateFlow<ImportQueue> = _queue.asStateFlow()

    private val _events = Channel<ImportEvent>(Channel.BUFFERED)
    /** Un seul collecteur (l'hôte d'import de l'interface) ; les événements attendent s'il n'y en a pas. */
    val events: Flow<ImportEvent> = _events.receiveAsFlow()

    /**
     * Lien reçu au lancement (onCreate, [fromLaunch]) ou appli ouverte
     * (onNewIntent). Renvoie false si ce n'est pas une URL d'import.
     */
    @Synchronized
    fun receive(url: String, fromLaunch: Boolean): Boolean {
        val result = parseImportUrl(url) ?: return false
        if (gate.shouldIgnore(url, fromLaunch)) return true
        val key = linkKey(url)
        when (result) {
            is ParseResult.Ok -> {
                seq += 1
                val received = PendingImport(seq, key, result.payload)
                _queue.update { current ->
                    if (current.items.any { it.key == key }) current else current.copy(items = current.items + received)
                }
            }
            is ParseResult.Error -> {
                gate.remember(key)
                post(ImportEvent.Message("Import refusé : ${result.error}"))
            }
        }
        return true
    }

    /**
     * Import traité (appliqué, annulé) : mémorisé — plus jamais réappliqué
     * s'il est relivré au lancement — puis retiré de la file. [id] null = la tête.
     */
    @Synchronized
    fun clearPending(id: Long? = null) {
        val target = _queue.value.items.firstOrNull { id == null || it.id == id } ?: return
        gate.remember(target.key)
        _queue.update { current -> current.copy(items = current.items.filter { it.id != target.id }) }
    }

    fun post(event: ImportEvent) {
        _events.trySend(event)
    }
}
