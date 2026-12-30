package com.revanss.app.analysis

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TranslationMemoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TranslationMemoryDatabase : RoomDatabase() {
    abstract fun translationMemoryDao(): TranslationMemoryDao

    companion object {
        @Volatile
        private var instance: TranslationMemoryDatabase? = null

        fun getInstance(context: Context): TranslationMemoryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TranslationMemoryDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }

        const val DATABASE_NAME = "revanss-translation-memory.db"
    }
}
