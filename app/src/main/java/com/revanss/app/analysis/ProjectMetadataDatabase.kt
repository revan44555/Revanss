package com.revanss.app.analysis

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Local-only project metadata store, separate from TM and glossary schemas. */
@Database(
    entities = [ProjectMetadataEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ProjectMetadataDatabase : RoomDatabase() {
    abstract fun projectMetadataDao(): ProjectMetadataDao

    companion object {
        @Volatile
        private var instance: ProjectMetadataDatabase? = null

        fun getInstance(context: Context): ProjectMetadataDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ProjectMetadataDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }

        const val DATABASE_NAME = "revanss-project.db"
    }
}
