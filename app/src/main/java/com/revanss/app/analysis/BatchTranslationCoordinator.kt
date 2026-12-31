package com.revanss.app.analysis

import kotlinx.coroutines.CancellationException
import java.security.MessageDigest

/**
 * Runs translation requests in batches with stable draft IDs, bounded retries
 * and a provider-scoped cache. A failing request never aborts the batch, and
 * re-running the same batch reproduces the same segment IDs so drafts stay
 * stable across scans. Every result still requires human review.
 */
class BatchTranslationCoordinator(
    private val provider: TranslationProvider,
    private val cache: TranslationCache = InMemoryTranslationCache(),
    private val maxAttempts: Int = 3
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1." }
    }

    interface TranslationCache {
        fun get(key: CacheKey): TranslationProvider.Result?
        fun put(key: CacheKey, result: TranslationProvider.Result)
    }

    class InMemoryTranslationCache : TranslationCache {
        private val entries = mutableMapOf<CacheKey, TranslationProvider.Result>()

        override fun get(key: CacheKey): TranslationProvider.Result? = entries[key]

        override fun put(key: CacheKey, result: TranslationProvider.Result) {
            entries[key] = result
        }
    }

    /** Cache identity: source content, locale pair and provider. */
    data class CacheKey(
        val sourceText: String,
        val sourceLocale: String,
        val targetLocale: String,
        val providerId: String
    )

    enum class Outcome { SUCCESS, FAILED }

    data class ItemResult(
        val request: TranslationProvider.Request,
        val segmentId: String,
        val outcome: Outcome,
        val result: TranslationProvider.Result? = null,
        val error: String? = null,
        val attempts: Int = 0
    ) {
        val draftSegment: TranslationMemoryEngine.Segment?
            get() = result?.let { it.toDraftSegment(request, segmentId) }
    }

    suspend fun translateBatch(requests: List<TranslationProvider.Request>): List<ItemResult> =
        requests.map { request -> translateOne(request) }

    private suspend fun translateOne(request: TranslationProvider.Request): ItemResult {
        val key = CacheKey(
            sourceText = request.sourceText,
            sourceLocale = request.sourceLocale,
            targetLocale = request.targetLocale,
            providerId = provider.providerId
        )
        val segmentId = stableSegmentId(key, request.resourceId, request.contextKey)

        if (request.sourceText.isBlank()) {
            return ItemResult(
                request = request, segmentId = segmentId, outcome = Outcome.FAILED,
                error = "Source text must not be blank."
            )
        }

        cache.get(key)?.let { cached ->
            return ItemResult(
                request = request, segmentId = segmentId, outcome = Outcome.SUCCESS,
                result = cached, attempts = 0
            )
        }

        var lastError: String? = null
        repeat(maxAttempts) { attempt ->
            try {
                val result = provider.translate(request)
                cache.put(key, result)
                return ItemResult(
                    request = request, segmentId = segmentId, outcome = Outcome.SUCCESS,
                    result = result, attempts = attempt + 1
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                lastError = error.message ?: error::class.simpleName.orEmpty()
            }
        }

        return ItemResult(
            request = request, segmentId = segmentId, outcome = Outcome.FAILED,
            error = lastError, attempts = maxAttempts
        )
    }

    /** Stable across runs and processes; unique per resource and context for identical text. */
    fun stableSegmentId(key: CacheKey, resourceId: String = "", contextKey: String = ""): String {
        val material = listOf(
            key.providerId, key.sourceLocale, key.targetLocale, key.sourceText, resourceId, contextKey
        ).joinToString("\u0000")
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return "seg-$hash"
    }
}
