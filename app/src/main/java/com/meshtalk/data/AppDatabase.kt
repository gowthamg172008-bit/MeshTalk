package com.meshtalk.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [MessageEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN imagePath TEXT")
                database.execSQL("ALTER TABLE messages ADD COLUMN mimeType TEXT")
                database.execSQL("ALTER TABLE messages ADD COLUMN fileName TEXT")
            }
        }
    }
}
