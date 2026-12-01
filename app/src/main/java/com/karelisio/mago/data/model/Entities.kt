package com.karelisio.mago.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Lignes telles que le Worker les renvoie (worker/migrations/0001_init.sql,
// sans household_id/rev) : mêmes noms de colonnes (snake_case) en base Room
// et en JSON. updated_at = last-write-wins (ISO UTC), deleted_at = suppression
// douce (null = vivante). Les lignes supprimées restent en base, les DAO les
// filtrent.

@Serializable
@Entity(tableName = "lists")
data class ListEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(defaultValue = "") val type: String = "",
    val position: Int = 0,
    @SerialName("is_private") @ColumnInfo(name = "is_private") val isPrivate: Boolean = false,
    @SerialName("owner_id") @ColumnInfo(name = "owner_id") val ownerId: String,
    @SerialName("created_at") @ColumnInfo(name = "created_at") val createdAt: String,
    @SerialName("updated_at") @ColumnInfo(name = "updated_at") val updatedAt: String,
    @SerialName("deleted_at") @ColumnInfo(name = "deleted_at") val deletedAt: String? = null
)

@Serializable
@Entity(tableName = "items", indices = [Index("list_id")])
data class ItemEntity(
    @PrimaryKey val id: String,
    @SerialName("list_id") @ColumnInfo(name = "list_id") val listId: String,
    val name: String,
    val qty: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    val note: String? = null,
    @SerialName("recipe_title") @ColumnInfo(name = "recipe_title") val recipeTitle: String? = null,
    val completed: Boolean = false,
    @SerialName("added_by") @ColumnInfo(name = "added_by") val addedBy: String,
    @SerialName("last_modified_by") @ColumnInfo(name = "last_modified_by") val lastModifiedBy: String,
    @SerialName("created_at") @ColumnInfo(name = "created_at") val createdAt: String,
    @SerialName("updated_at") @ColumnInfo(name = "updated_at") val updatedAt: String,
    @SerialName("deleted_at") @ColumnInfo(name = "deleted_at") val deletedAt: String? = null
)

/**
 * Catégorie (de liste ou d'article) telle que l'app la manipule : les deux
 * tables ont les mêmes colonnes, les DAO lisent/écrivent cette classe via
 * [ListCategoryEntity] / [ItemCategoryEntity] (qui ne servent qu'au schéma).
 */
@Serializable
data class Category(
    val id: String,
    val name: String,
    @SerialName("created_by") @ColumnInfo(name = "created_by") val createdBy: String,
    @SerialName("created_at") @ColumnInfo(name = "created_at") val createdAt: String,
    @SerialName("updated_at") @ColumnInfo(name = "updated_at") val updatedAt: String,
    @SerialName("deleted_at") @ColumnInfo(name = "deleted_at") val deletedAt: String? = null
)

@Entity(tableName = "list_categories")
data class ListCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "created_by") val createdBy: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null
)

@Entity(tableName = "item_categories")
data class ItemCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "created_by") val createdBy: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null
)

/**
 * Entrée de la file de sync hors ligne. `seq` = ordre d'envoi : une nouvelle
 * version d'une ligne déjà en file la remplace sur place (même `seq`), jamais
 * en fin de file. `row_json` = ligne JSON brute (complète, ou partielle si
 * `patch`). `version` = UUID neuf à chaque mise en file.
 */
@Entity(
    tableName = "sync_queue",
    indices = [Index(value = ["table_name", "row_id"], unique = true)]
)
data class QueueEntryEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    @ColumnInfo(name = "table_name") val tableName: String,
    @ColumnInfo(name = "row_id") val rowId: String,
    @ColumnInfo(name = "row_json") val rowJson: String,
    val version: String,
    val patch: Boolean = false,
    @ColumnInfo(name = "enqueued_at") val enqueuedAt: String
)

/** Journal des écritures refusées par le Worker (20 dernières). */
@Entity(tableName = "sync_errors")
data class SyncErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: String,
    @ColumnInfo(name = "table_name") val tableName: String,
    @ColumnInfo(name = "row_id") val rowId: String,
    val message: String
)

/** Petites valeurs clé/valeur (curseur de sync). */
@Entity(tableName = "meta")
data class MetaEntry(
    @PrimaryKey val key: String,
    val value: String
)
