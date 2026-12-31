package com.revanss.app.analysis

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TranslationMemoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(segment: TranslationMemoryEntity)

    /** Room executes list inserts transactionally; duplicate IDs abort instead of overwriting. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(segments: List<TranslationMemoryEntity>)

    /** Repeated scans skip existing IDs and never overwrite reviewed entries. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(segments: List<TranslationMemoryEntity>): List<Long>

    @Update
    suspend fun update(segment: TranslationMemoryEntity): Int

    @Query("SELECT * FROM translation_memory_segments WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): TranslationMemoryEntity?

    @Query(
        """
        SELECT * FROM translation_memory_segments
        WHERE sourceLocale = :sourceLocale AND targetLocale = :targetLocale
        ORDER BY updatedAtEpochMillis DESC, id ASC
        """
    )
    fun observeLocalePair(sourceLocale: String, targetLocale: String): Flow<List<TranslationMemoryEntity>>

    @Query(
        """
        SELECT * FROM translation_memory_segments
        WHERE sourceLocale = :sourceLocale
          AND targetLocale = :targetLocale
          AND status = 'APPROVED'
        ORDER BY updatedAtEpochMillis DESC, id ASC
        LIMIT :limit
        """
    )
    suspend fun findApprovedCandidates(
        sourceLocale: String,
        targetLocale: String,
        limit: Int
    ): List<TranslationMemoryEntity>

    @Query("UPDATE translation_memory_segments SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String): Int

    @Query("DELETE FROM translation_memory_segments WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query(FIND_APPROVED_CANDIDATES_RANKED_QUERY)
    suspend fun findApprovedCandidatesRanked(
        sourceLocale: String,
        targetLocale: String,
        resourceId: String,
        contextKey: String,
        resourceKind: String,
        placeholderSignature: String,
        markupSignature: String,
        glossaryVersion: Int?,
        sourceHash: String,
        limit: Int
    ): List<TranslationMemoryEntity>

    @Query(
        """
        SELECT * FROM translation_memory_segments
        WHERE sourceLocale = :sourceLocale AND targetLocale = :targetLocale
        ORDER BY updatedAtEpochMillis DESC, id ASC
        """
    )
    suspend fun getLocalePair(sourceLocale: String, targetLocale: String): List<TranslationMemoryEntity>

    @Query(
        """
        SELECT * FROM translation_memory_segments
        WHERE targetLocale = :targetLocale AND status = 'APPROVED'
        ORDER BY updatedAtEpochMillis DESC, id ASC
        """
    )
    suspend fun getApprovedForTarget(targetLocale: String): List<TranslationMemoryEntity>

    @Query("SELECT COUNT(*) FROM translation_memory_segments")
    suspend fun count(): Int

    companion object {
        const val FIND_APPROVED_CANDIDATES_RANKED_QUERY =
            "SELECT * FROM translation_memory_segments " +
                "WHERE sourceLocale = :sourceLocale AND targetLocale = :targetLocale " +
                "AND status = 'APPROVED' " +
                "AND (:resourceKind = '' OR resourceKind = :resourceKind) " +
                "AND (:placeholderSignature = '' OR placeholderSignature = :placeholderSignature) " +
                "AND (:markupSignature = '' OR markupSignature = :markupSignature) " +
                "AND (:glossaryVersion IS NULL OR glossaryVersion = :glossaryVersion) " +
                "ORDER BY CASE WHEN resourceId = :resourceId AND contextKey = :contextKey " +
                "AND :resourceId != '' AND :contextKey != '' THEN 0 ELSE 1 END, " +
                "CASE WHEN sourceHash = :sourceHash THEN 0 ELSE 1 END, " +
                "updatedAtEpochMillis DESC, id ASC LIMIT :limit"
    }
}
