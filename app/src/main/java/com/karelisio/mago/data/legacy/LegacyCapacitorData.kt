package com.karelisio.mago.data.legacy

import com.karelisio.mago.data.model.MagoJson
import com.karelisio.mago.data.model.SyncTable
import com.karelisio.mago.data.model.rowId
import com.karelisio.mago.data.prefs.Session
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

// Lecture pure des données laissées par l'ancienne appli Capacitor dans ses
// Preferences (valeurs = chaînes JSON brutes) : `offlineQueue.ts`
// (QueueEntry) et `AuthContext.tsx` (mago_device_v1), dans l'historique git.

/** Entrée valide de l'ancienne file `mago_sync_queue_v1`. */
data class LegacyQueueEntry(
    val table: SyncTable,
    val row: JsonObject,
    val patch: Boolean
)

private fun parseJson(raw: String?): JsonElement? =
    raw?.takeIf { it.isNotBlank() }?.let { runCatching { MagoJson.parseToJsonElement(it) }.getOrNull() }

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }

/**
 * `[{table, row, enqueuedAt, version?, patch?, attempts?}, …]` → entrées
 * valides (table connue, `row.id` textuel non vide), dans l'ordre. Les autres
 * sont ignorées ; `version`/`enqueuedAt`/`attempts` ne servent plus (nouvelle
 * version à la mise en file).
 */
fun parseLegacyQueue(raw: String?): List<LegacyQueueEntry> {
    val array = parseJson(raw) as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val entry = element as? JsonObject ?: return@mapNotNull null
        val table = SyncTable.fromWire(entry.string("table")) ?: return@mapNotNull null
        val row = entry["row"] as? JsonObject ?: return@mapNotNull null
        if (row.rowId().isNullOrEmpty()) return@mapNotNull null
        val patch = (entry["patch"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
        LegacyQueueEntry(table, row, patch)
    }
}

/** `{token, member_id, household_id}` → session, null si incomplet ou illisible. */
fun parseLegacyDevice(raw: String?): Session? {
    val obj = parseJson(raw) as? JsonObject ?: return null
    val token = obj.string("token") ?: return null
    val member = obj.string("member_id") ?: return null
    val household = obj.string("household_id") ?: return null
    return Session(token, member, household)
}
