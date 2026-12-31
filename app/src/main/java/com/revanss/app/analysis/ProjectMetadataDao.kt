package com.revanss.app.analysis

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ProjectMetadataDao {
    @Query("SELECT * FROM project_metadata WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): ProjectMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProjectMetadataEntity)
}
