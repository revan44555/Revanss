package com.revanss.app.analysis

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Separate glossary store so the translation memory schema stays untouched. */
@Database(
    entities = [GlossaryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GlossaryDatabase : RoomDatabase() {
    abstract fun glossaryDao(): GlossaryDao

    companion object {
        @Volatile
        private var instance: GlossaryDatabase? = null

        fun getInstance(context: Context): GlossaryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GlossaryDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }

        const val DATABASE_NAME = "revanss-glossary.db"
    }
}
