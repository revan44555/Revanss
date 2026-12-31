package com.revanss.app.analysis

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface GlossaryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: GlossaryEntity)

    @Query(
        """
        SELECT * FROM glossary_entries
        WHERE sourceLocale = :sourceLocale AND targetLocale = :targetLocale
        ORDER BY id ASC
        """
    )
    suspend fun getLocalePair(sourceLocale: String, targetLocale: String): List<GlossaryEntity>

    @Query("UPDATE glossary_entries SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String): Int

    @Query("DELETE FROM glossary_entries WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT COUNT(*) FROM glossary_entries")
    suspend fun count(): Int
}
