package com.karelisio.mago.data.legacy

import android.content.Context
import androidx.core.content.edit
import com.karelisio.mago.data.db.MagoDatabase
import com.karelisio.mago.data.db.RoomSyncStore
import com.karelisio.mago.data.prefs.SessionStore
import com.karelisio.mago.data.sync.SyncQueue

/**
 * Reprise d'une installation de l'ancienne appli Capacitor (même
 * applicationId : ses Preferences "CapacitorStorage" sont toujours là) :
 * session de l'appareil et écritures encore en file. Le cache local n'est pas
 * repris : le curseur part de 0, la première sync refait un pull complet.
 * Idempotent : les clés reprises sont supprimées ensuite, et une reprise
 * interrompue rejouée remplace les entrées de file sur place.
 */
class CapacitorMigration(
    context: Context,
    private val sessionStore: SessionStore,
    private val queue: SyncQueue,
    private val db: MagoDatabase,
    private val onSessionRestored: () -> Unit = {}
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Vrai s'il reste quelque chose à reprendre ou à nettoyer (lecture des préférences seulement). */
    fun hasLegacyData(): Boolean = ALL_KEYS.any(prefs::contains)

    suspend fun run() {
        if (!hasLegacyData()) return

        val restored = parseLegacyDevice(prefs.getString(KEY_DEVICE, null))
            ?.let(sessionStore::restoreFromCapacitor) == true
        if (restored) onSessionRestored()

        // Sans session, ces écritures partiraient plus tard vers un autre foyer :
        // on ne les reprend que pour l'appareil appairé.
        if (sessionStore.session.value != null) {
            val entries = parseLegacyQueue(prefs.getString(KEY_QUEUE, null))
            if (entries.isNotEmpty()) {
                val store = RoomSyncStore(db)
                db.transactionRunner.inTransaction {
                    for (entry in entries) {
                        queue.enqueue(entry.table, entry.row, entry.patch)
                        // Ligne complète : visible tout de suite, même hors ligne.
                        if (!entry.patch) store.upsertServerRows(entry.table, listOf(entry.row))
                    }
                }
            }
        }

        prefs.edit { ALL_KEYS.forEach(::remove) }
    }

    companion object {
        const val PREFS_NAME = "CapacitorStorage"
        const val KEY_DEVICE = "mago_device_v1"
        const val KEY_QUEUE = "mago_sync_queue_v1"
        private val ALL_KEYS = listOf(
            KEY_DEVICE,
            KEY_QUEUE,
            "mago_store_v1",
            "mago_handled_links_v1",
            "mago_sync_error_log_v1"
        )
    }
}
