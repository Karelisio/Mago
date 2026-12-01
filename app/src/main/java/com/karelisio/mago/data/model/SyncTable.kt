package com.karelisio.mago.data.model

/** Tables synchronisées avec le Worker (noms identiques côté serveur : `worker/src/sync.ts`). */
enum class SyncTable(val wire: String) {
    LISTS("lists"),
    ITEMS("items"),
    LIST_CATEGORIES("list_categories"),
    ITEM_CATEGORIES("item_categories");

    companion object {
        fun fromWire(value: String?): SyncTable? = entries.firstOrNull { it.wire == value }
    }
}

/** Clé d'une ligne dans la file / le cache (équivalent de `pendingKey()` côté JS). */
data class RowKey(val table: SyncTable, val id: String)

/** Catégories de listes ou d'articles : même structure, table différente. */
enum class CategoryKind(val table: SyncTable) {
    LIST(SyncTable.LIST_CATEGORIES),
    ITEM(SyncTable.ITEM_CATEGORIES)
}
