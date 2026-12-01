package com.karelisio.mago.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.karelisio.mago.data.model.ItemCategoryEntity
import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListCategoryEntity
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.MetaEntry
import com.karelisio.mago.data.model.QueueEntryEntity
import com.karelisio.mago.data.model.SyncErrorEntity
import com.karelisio.mago.data.sync.TransactionRunner

@Database(
    entities = [
        ListEntity::class,
        ItemEntity::class,
        ListCategoryEntity::class,
        ItemCategoryEntity::class,
        QueueEntryEntity::class,
        SyncErrorEntity::class,
        MetaEntry::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MagoDatabase : RoomDatabase() {
    abstract fun listDao(): ListDao
    abstract fun itemDao(): ItemDao
    abstract fun categoryDao(): CategoryDao
    abstract fun queueDao(): QueueDao
    abstract fun syncErrorDao(): SyncErrorDao
    abstract fun metaDao(): MetaDao

    /** Transactions Room (réentrantes) pour la logique pure (file, moteur de sync). */
    val transactionRunner: TransactionRunner = object : TransactionRunner {
        override suspend fun <T> inTransaction(block: suspend () -> T): T = withTransaction { block() }
    }

    companion object {
        fun build(context: Context): MagoDatabase =
            Room.databaseBuilder(context.applicationContext, MagoDatabase::class.java, "mago.db")
                .build()
    }
}
