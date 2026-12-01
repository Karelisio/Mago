package com.karelisio.mago.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.ItemCategoryEntity
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListCategoryEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.MetaEntry
import com.karelisio.mago.data.model.QueueEntryEntity
import com.karelisio.mago.data.model.SyncErrorEntity
import com.karelisio.mago.data.sync.QueueKey
import com.karelisio.mago.data.sync.QueueStorage
import kotlinx.coroutines.flow.Flow

@Dao
interface ListDao {
    /** Listes vivantes, par `created_at` croissant (le widget prend la première par défaut). */
    @Query("SELECT * FROM lists WHERE deleted_at IS NULL ORDER BY created_at ASC, id ASC")
    fun observeLive(): Flow<List<ListEntity>>

    @Query("SELECT * FROM lists WHERE id = :id AND deleted_at IS NULL")
    fun observe(id: String): Flow<ListEntity?>

    @Query("SELECT * FROM lists WHERE deleted_at IS NULL ORDER BY created_at ASC, id ASC")
    suspend fun live(): List<ListEntity>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun get(id: String): ListEntity?

    @Query("SELECT MAX(position) FROM lists WHERE deleted_at IS NULL AND type = :type")
    suspend fun maxPosition(type: String): Int?

    @Upsert
    suspend fun upsert(rows: List<ListEntity>)

    @Query("DELETE FROM lists WHERE id = :id")
    suspend fun delete(id: String)
}

/** Nombre d'articles restants d'une liste ([ItemDao.observeRemainingCounts]). */
data class RemainingCount(val listId: String, val remaining: Int)

@Dao
interface ItemDao {
    /** Articles vivants d'une liste (tri fin dans le dépôt : Collator fr). */
    @Query("SELECT * FROM items WHERE list_id = :listId AND deleted_at IS NULL")
    fun observeLive(listId: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: String): ItemEntity?

    /**
     * Articles restants (vivants, non cochés) par liste, en une seule requête
     * pour tout l'écran des listes. Une liste sans article restant n'a pas de ligne.
     */
    @Query(
        "SELECT list_id AS listId, COUNT(*) AS remaining FROM items " +
            "WHERE deleted_at IS NULL AND completed = 0 GROUP BY list_id"
    )
    fun observeRemainingCounts(): Flow<List<RemainingCount>>

    @Query("SELECT * FROM items WHERE list_id = :listId AND deleted_at IS NULL AND completed = 1")
    suspend fun liveCompleted(listId: String): List<ItemEntity>

    /** Articles vivants d'une liste (import externe : base de la fusion). */
    @Query("SELECT * FROM items WHERE list_id = :listId AND deleted_at IS NULL")
    suspend fun live(listId: String): List<ItemEntity>

    @Upsert
    suspend fun upsert(rows: List<ItemEntity>)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM list_categories WHERE deleted_at IS NULL")
    fun observeLiveListCategories(): Flow<List<Category>>

    @Query("SELECT * FROM item_categories WHERE deleted_at IS NULL")
    fun observeLiveItemCategories(): Flow<List<Category>>

    @Query("SELECT * FROM list_categories WHERE deleted_at IS NULL")
    suspend fun liveListCategories(): List<Category>

    @Query("SELECT * FROM item_categories WHERE deleted_at IS NULL")
    suspend fun liveItemCategories(): List<Category>

    @Query("SELECT * FROM list_categories WHERE id = :id")
    suspend fun getListCategory(id: String): Category?

    @Query("SELECT * FROM item_categories WHERE id = :id")
    suspend fun getItemCategory(id: String): Category?

    @Upsert(entity = ListCategoryEntity::class)
    suspend fun upsertListCategories(rows: List<Category>)

    @Upsert(entity = ItemCategoryEntity::class)
    suspend fun upsertItemCategories(rows: List<Category>)

    @Query("DELETE FROM list_categories WHERE id = :id")
    suspend fun deleteListCategory(id: String)

    @Query("DELETE FROM item_categories WHERE id = :id")
    suspend fun deleteItemCategory(id: String)
}

@Dao
interface QueueDao : QueueStorage {
    @Query("SELECT * FROM sync_queue WHERE table_name = :tableName AND row_id = :rowId")
    override suspend fun find(tableName: String, rowId: String): QueueEntryEntity?

    @Insert
    override suspend fun insert(entry: QueueEntryEntity): Long

    @Update
    override suspend fun update(entry: QueueEntryEntity)

    @Query("DELETE FROM sync_queue WHERE table_name = :tableName AND row_id = :rowId AND version = :version")
    override suspend fun deleteIfVersion(tableName: String, rowId: String, version: String): Int

    @Query("SELECT * FROM sync_queue ORDER BY seq ASC LIMIT :limit")
    override suspend fun first(limit: Int): List<QueueEntryEntity>

    @Query("SELECT COUNT(*) FROM sync_queue")
    override suspend fun count(): Int

    @Query("SELECT table_name AS tableName, row_id AS rowId FROM sync_queue")
    override suspend fun keys(): List<QueueKey>

    @Query("DELETE FROM sync_queue")
    override suspend fun clear()

    @Query("SELECT COUNT(*) FROM sync_queue")
    fun observeCount(): Flow<Int>
}

@Dao
interface SyncErrorDao {
    @Insert
    suspend fun insert(error: SyncErrorEntity)

    /** Ne garde que les [keep] erreurs les plus récentes. */
    @Query("DELETE FROM sync_errors WHERE id NOT IN (SELECT id FROM sync_errors ORDER BY id DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("SELECT * FROM sync_errors ORDER BY id DESC")
    fun observeAll(): Flow<List<SyncErrorEntity>>

    @Query("DELETE FROM sync_errors")
    suspend fun clear()
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entry: MetaEntry)
}
