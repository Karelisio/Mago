package com.karelisio.mago.data.api

import com.karelisio.mago.data.model.SyncTable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Erreur du Worker : [status] = code HTTP, 0 si le serveur est injoignable
 * (réseau absent, délai dépassé) — jamais traité comme un refus.
 */
class ApiException(val status: Int, message: String, cause: Throwable? = null) : Exception(message, cause) {
    val isNetwork: Boolean get() = status == 0
}

@Serializable
data class PairResponse(
    val token: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("household_id") val householdId: String
)

@Serializable
data class PairCode(
    val code: String,
    /** Expiration (ms depuis l'epoch). */
    @SerialName("expires_at") val expiresAt: Long
)

@Serializable
data class MeResponse(
    @SerialName("member_id") val memberId: String,
    @SerialName("household_id") val householdId: String,
    val members: Int = 0,
    val devices: Int = 0
)

@Serializable
data class SyncChange(
    val table: String,
    val row: JsonObject,
    val patch: Boolean = false
)

@Serializable
data class SyncRequest(
    val since: Long,
    val changes: List<SyncChange>
)

/** Lignes par table, telles que le Worker les renvoie (JSON brut). */
@Serializable
data class TableRows(
    val lists: List<JsonObject> = emptyList(),
    val items: List<JsonObject> = emptyList(),
    @SerialName("list_categories") val listCategories: List<JsonObject> = emptyList(),
    @SerialName("item_categories") val itemCategories: List<JsonObject> = emptyList()
) {
    operator fun get(table: SyncTable): List<JsonObject> = when (table) {
        SyncTable.LISTS -> lists
        SyncTable.ITEMS -> items
        SyncTable.LIST_CATEGORIES -> listCategories
        SyncTable.ITEM_CATEGORIES -> itemCategories
    }
}

@Serializable
data class SyncResponse(
    /** "ok" | "stale" | "rejected" | "missing", une valeur par écriture envoyée. */
    val results: List<String> = emptyList(),
    val reasons: List<String?> = emptyList(),
    val rows: TableRows = TableRows(),
    val conflicts: TableRows = TableRows(),
    val cursor: Long
)

@Serializable
internal data class ErrorBody(val error: String? = null)
