package com.revanss.app.analysis

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class TranslationMemoryRepositoryTest {
    @Test
    fun runsCandidateMatchingOffTheCallingThread() = runBlocking {
        val callingThread = Thread.currentThread().name
        val matchThread = AtomicReference<String?>()
        val engine = ThreadRecordingEngine(matchThread)
        val dao = FakeTranslationMemoryDao(
            listOf(
                TranslationMemoryEntity(
                    id = "approved",
                    sourceLocale = "en",
                    targetLocale = "tr",
                    sourceText = "Open inventory",
                    targetText = "Envanteri aç",
                    resourceId = "inventory",
                    contextKey = "inventory-screen",
                    resourceKind = "STRING",
                    placeholderSignature = "",
                    markupSignature = "",
                    glossaryVersion = 1,
                    status = "APPROVED",
                    sourceHash = TranslationMemoryEngine.fingerprint("en", "Open inventory"),
                    provenance = "TEST",
                    updatedAtEpochMillis = 1L
                )
            )
        )
        val repository = TranslationMemoryRepository(dao, engine)
        val query = TranslationMemoryEngine.Query(
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = "Open inventory",
            resourceId = "inventory",
            contextKey = "inventory-screen",
            glossaryVersion = 1
        )

        val matches = repository.findMatches(query)

        assertEquals(1, matches.size)
        assertEquals(TranslationMemoryEngine.MatchTier.CONTEXT_EXACT, matches.single().tier)
        assertNotEquals(callingThread, matchThread.get())
        assertTrue(matchThread.get().orEmpty().isNotBlank())
    }

    @Test
    fun runsBatchValidationOffTheCallingThread() = runBlocking {
        val callingThread = Thread.currentThread().name
        val validationThread = AtomicReference<String?>()
        val engine = ValidationRecordingEngine(validationThread)
        val repository = TranslationMemoryRepository(FakeTranslationMemoryDao(emptyList()), engine)
        val segment = TranslationMemoryEngine.Segment(
            id = "draft",
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = "Open inventory",
            targetText = "Envanteri aç",
            status = TranslationMemoryEngine.Status.DRAFT
        )

        assertEquals(1, repository.addAll(listOf(segment)))
        assertNotEquals(callingThread, validationThread.get())
        assertTrue(validationThread.get().orEmpty().isNotBlank())
    }

    private class ValidationRecordingEngine(
        private val validationThread: AtomicReference<String?>
    ) : TranslationMemoryEngine() {
        override fun validate(
            segments: List<TranslationMemoryEngine.Segment>
        ): List<TranslationMemoryEngine.ValidationFinding> {
            validationThread.set(Thread.currentThread().name)
            return super.validate(segments)
        }
    }

    private class ThreadRecordingEngine(
        private val matchThread: AtomicReference<String?>
    ) : TranslationMemoryEngine() {
        override fun findMatches(
            query: TranslationMemoryEngine.Query,
            segments: List<TranslationMemoryEngine.Segment>,
            limit: Int,
            minimumFuzzyScore: Int
        ): List<TranslationMemoryEngine.Match> {
            matchThread.set(Thread.currentThread().name)
            return super.findMatches(query, segments, limit, minimumFuzzyScore)
        }
    }

    private class FakeTranslationMemoryDao(
        private val rows: List<TranslationMemoryEntity>
    ) : TranslationMemoryDao {
        override suspend fun insert(segment: TranslationMemoryEntity) = Unit
        override suspend fun insertAll(segments: List<TranslationMemoryEntity>) = Unit
        override suspend fun insertAllIfAbsent(segments: List<TranslationMemoryEntity>): List<Long> =
            segments.map { 1L }
        override suspend fun update(segment: TranslationMemoryEntity): Int = 0
        override suspend fun findById(id: String): TranslationMemoryEntity? = rows.firstOrNull { it.id == id }
        override fun observeLocalePair(sourceLocale: String, targetLocale: String): Flow<List<TranslationMemoryEntity>> =
            flowOf(rows)
        override suspend fun findApprovedCandidates(sourceLocale: String, targetLocale: String, limit: Int) =
            rows.take(limit)
        override suspend fun updateStatus(id: String, status: String): Int = 0
        override suspend fun deleteById(id: String): Int = 0
        override suspend fun findApprovedCandidatesRanked(
            sourceLocale: String,
            targetLocale: String,
            resourceId: String,
            contextKey: String,
            sourceHash: String,
            limit: Int
        ): List<TranslationMemoryEntity> = rows.take(limit)
        override suspend fun getLocalePair(sourceLocale: String, targetLocale: String): List<TranslationMemoryEntity> =
            rows
        override suspend fun count(): Int = rows.size
    }
}
