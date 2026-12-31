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
    fun editedDraftCanBeCompletedAndApproved() = runBlocking {
        val draft = TranslationMemoryEngine.Segment(
            id = "scan-draft",
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = "You have %d gems",
            targetText = "",
            resourceId = "res-gems",
            contextKey = "PLURAL:gems:other",
            resourceKind = "PLURAL",
            placeholderSignature = "%d",
            status = TranslationMemoryEngine.Status.DRAFT
        )
        val dao = FakeTranslationMemoryDao(listOf(TranslationMemoryEntityMapper.fromSegment(draft)))
        val repository = TranslationMemoryRepository(dao)
        val edited = draft.copy(targetText = "Senin %d mücevherin var")

        assertTrue(repository.update(edited))
        assertTrue(repository.setStatus(draft.id, TranslationMemoryEngine.Status.APPROVED))

        val saved = TranslationMemoryEntityMapper.toSegment(dao.findById(draft.id)!!)
        assertEquals(TranslationMemoryEngine.Status.APPROVED, saved.status)
        assertEquals(edited.targetText, saved.targetText)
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

    @Test
    fun listsApprovedSegmentsForTargetAcrossSources() = runBlocking {
        fun entity(id: String, targetLocale: String, status: String) = TranslationMemoryEntity(
            id = id, sourceLocale = "en", targetLocale = targetLocale,
            sourceText = "Source $id", targetText = "Target $id",
            resourceId = "res-$id", contextKey = "", resourceKind = "STRING",
            placeholderSignature = "", markupSignature = "", glossaryVersion = null,
            status = status, sourceHash = TranslationMemoryEngine.fingerprint("en", "Source $id"),
            provenance = "TEST", updatedAtEpochMillis = 1L
        )
        val repository = TranslationMemoryRepository(FakeTranslationMemoryDao(listOf(
            entity("approved-tr", "tr", "APPROVED"),
            entity("draft-tr", "tr", "DRAFT"),
            entity("approved-de", "de", "APPROVED")
        )))
        val result = repository.listApprovedForTarget("tr")
        assertEquals(listOf("approved-tr"), result.map { it.id })
    }

    @Test
    fun rejectingASegmentRemovesItFromApprovedMatches() = runBlocking {
        val segment = TranslationMemoryEngine.Segment(
            id = "reject-me", sourceLocale = "en", targetLocale = "tr",
            sourceText = "Hello", targetText = "Merhaba",
            status = TranslationMemoryEngine.Status.APPROVED
        )
        val repository = TranslationMemoryRepository(
            FakeTranslationMemoryDao(listOf(TranslationMemoryEntityMapper.fromSegment(segment)))
        )
        val query = TranslationMemoryEngine.Query(sourceLocale = "en", targetLocale = "tr", sourceText = "Hello")
        assertEquals(1, repository.findMatches(query).size)
        repository.setStatus("reject-me", TranslationMemoryEngine.Status.REJECTED)
        assertTrue(repository.findMatches(query).isEmpty())
    }

    private class FakeTranslationMemoryDao(
        rows: List<TranslationMemoryEntity>
    ) : TranslationMemoryDao {
        private val rows = rows.toMutableList()
        override suspend fun insert(segment: TranslationMemoryEntity) = Unit
        override suspend fun insertAll(segments: List<TranslationMemoryEntity>) = Unit
        override suspend fun insertAllIfAbsent(segments: List<TranslationMemoryEntity>): List<Long> =
            segments.map { 1L }
        override suspend fun update(segment: TranslationMemoryEntity): Int {
            val index = rows.indexOfFirst { it.id == segment.id }
            if (index < 0) return 0
            rows[index] = segment
            return 1
        }
        override suspend fun findById(id: String): TranslationMemoryEntity? = rows.firstOrNull { it.id == id }
        override fun observeLocalePair(sourceLocale: String, targetLocale: String): Flow<List<TranslationMemoryEntity>> =
            flowOf(rows)
        override suspend fun findApprovedCandidates(sourceLocale: String, targetLocale: String, limit: Int) =
            rows.take(limit)
        override suspend fun updateStatus(id: String, status: String): Int {
            val index = rows.indexOfFirst { it.id == id }
            if (index < 0) return 0
            rows[index] = rows[index].copy(status = status)
            return 1
        }
        override suspend fun deleteById(id: String): Int {
            val index = rows.indexOfFirst { it.id == id }
            if (index < 0) return 0
            rows.removeAt(index)
            return 1
        }
        override suspend fun findApprovedCandidatesRanked(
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
        ): List<TranslationMemoryEntity> = rows.take(limit)
        override suspend fun getLocalePair(sourceLocale: String, targetLocale: String): List<TranslationMemoryEntity> =
            rows
        override suspend fun getApprovedForTarget(targetLocale: String): List<TranslationMemoryEntity> =
            rows.filter { it.targetLocale == targetLocale && it.status == "APPROVED" }
        override suspend fun count(): Int = rows.size
    }
}
