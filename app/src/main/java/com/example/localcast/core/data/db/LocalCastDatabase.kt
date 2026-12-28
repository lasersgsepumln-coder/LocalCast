package com.example.localcast.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PeerEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        AttachmentEntity::class,
        TransferEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class LocalCastDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun transferDao(): TransferDao

    companion object {
        @Volatile
        private var INSTANCE: LocalCastDatabase? = null

        fun getInstance(context: Context): LocalCastDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LocalCastDatabase::class.java,
                    "localcast.db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
