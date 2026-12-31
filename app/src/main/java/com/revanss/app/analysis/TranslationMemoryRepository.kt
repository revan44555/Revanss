package com.revanss.app.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Local persistence boundary for Translation Memory.
 * Imports are append-only: conflicting IDs fail rather than silently replacing reviewed data.
 */
class TranslationMemoryRepository(
    private val dao: TranslationMemoryDao,
    private val engine: TranslationMemoryEngine = TranslationMemoryEngine()
) {
    suspend fun add(segment: TranslationMemoryEngine.Segment) {
        requireValid(listOf(segment))
        dao.insert(TranslationMemoryEntityMapper.fromSegment(segment))
    }

    suspend fun addAll(segments: List<TranslationMemoryEngine.Segment>): Int {
        requireValid(segments)
        require(segments.map { it.id }.distinct().size == segments.size) {
            "Import contains duplicate segment IDs."
        }
        if (segments.isEmpty()) return 0
        dao.insertAll(segments.map(TranslationMemoryEntityMapper::fromSegment))
        return segments.size
    }

    data class BatchInsertResult(val inserted: Int, val skipped: Int)

    suspend fun addAllIfAbsent(segments: List<TranslationMemoryEngine.Segment>): BatchInsertResult {
        requireValid(segments)
        require(segments.map { it.id }.distinct().size == segments.size) { "Import contains duplicate segment IDs." }
        if (segments.isEmpty()) return BatchInsertResult(0, 0)
        val rowIds = dao.insertAllIfAbsent(segments.map(TranslationMemoryEntityMapper::fromSegment))
        val inserted = rowIds.count { it != -1L }
        return BatchInsertResult(inserted, rowIds.size - inserted)
    }

    suspend fun update(segment: TranslationMemoryEngine.Segment): Boolean {
        requireValid(listOf(segment))
        return dao.update(TranslationMemoryEntityMapper.fromSegment(segment)) == 1
    }

    suspend fun setStatus(id: String, status: TranslationMemoryEngine.Status): Boolean {
        val existing = dao.findById(id) ?: return false
        val updated = TranslationMemoryEntityMapper.toSegment(existing).copy(status = status)
        requireValid(listOf(updated))
        return dao.updateStatus(id, status.name) == 1
    }

    suspend fun remove(id: String): Boolean = dao.deleteById(id) == 1

    suspend fun count(): Int = dao.count()

    suspend fun list(sourceLocale: String, targetLocale: String): List<TranslationMemoryEngine.Segment> =
        dao.getLocalePair(canonicalLocale(sourceLocale), canonicalLocale(targetLocale))
            .map(TranslationMemoryEntityMapper::toSegment)

    /** Approved segments for a target locale across any source locale, for patch planning. */
    suspend fun listApprovedForTarget(targetLocale: String): List<TranslationMemoryEngine.Segment> =
        dao.getApprovedForTarget(canonicalLocale(targetLocale)).map(TranslationMemoryEntityMapper::toSegment)

    fun observe(sourceLocale: String, targetLocale: String): Flow<List<TranslationMemoryEngine.Segment>> =
        dao.observeLocalePair(canonicalLocale(sourceLocale), canonicalLocale(targetLocale)).map { entities ->
            entities.map(TranslationMemoryEntityMapper::toSegment)
        }

    suspend fun findMatches(
        query: TranslationMemoryEngine.Query,
        limit: Int = TranslationMemoryEngine.DEFAULT_LIMIT,
        minimumFuzzyScore: Int = TranslationMemoryEngine.DEFAULT_MINIMUM_FUZZY_SCORE
    ): List<TranslationMemoryEngine.Match> {
        val sourceTag = canonicalLocale(query.sourceLocale)
        val targetTag = canonicalLocale(query.targetLocale)
        val candidates = dao.findApprovedCandidatesRanked(
            sourceLocale = sourceTag,
            targetLocale = targetTag,
            resourceId = query.resourceId,
            contextKey = query.contextKey,
            resourceKind = query.resourceKind,
            placeholderSignature = query.placeholderSignature,
            markupSignature = query.markupSignature,
            glossaryVersion = query.glossaryVersion,
            sourceHash = TranslationMemoryEngine.fingerprint(sourceTag, query.sourceText),
            limit = MAX_CANDIDATES
        )
            .map(TranslationMemoryEntityMapper::toSegment)
        return withContext(Dispatchers.Default) {
            engine.findMatches(query, candidates, limit, minimumFuzzyScore)
        }
    }

    private suspend fun requireValid(segments: List<TranslationMemoryEngine.Segment>) {
        val errors = withContext(Dispatchers.Default) {
            engine.validate(segments).filter {
                it.severity == TranslationMemoryEngine.Severity.ERROR
            }
        }
        require(errors.isEmpty()) {
            errors.joinToString("; ") { "${it.code}: ${it.message}" }
        }
    }

    private fun canonicalLocale(value: String): String =
        java.util.Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    companion object {
        const val MAX_CANDIDATES = 500
    }
}
