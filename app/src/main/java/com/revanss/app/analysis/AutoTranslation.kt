package com.revanss.app.analysis

/**
 * Translates pending Turkish drafts with the user's configured provider and approves only
 * the results that pass deterministic QA. Nothing is approved without a clean gate, and
 * each run is capped so a large scan cannot issue an unbounded number of requests.
 */
object AutoTranslation {
    /** Maximum number of drafts sent to the provider in one automatic run. */
    const val LIMIT_PER_RUN = 200

    data class Summary(val attempted: Int, val translated: Int, val approved: Int, val failed: Int)

    suspend fun translateAndApprove(
        repository: TranslationMemoryRepository,
        sourceLocale: String,
        targetLocale: String,
        provider: TranslationProvider,
        engine: TranslationMemoryEngine = TranslationMemoryEngine(),
        limit: Int = LIMIT_PER_RUN
    ): Summary {
        val drafts = repository.list(sourceLocale, targetLocale)
            .filter { it.status == TranslationMemoryEngine.Status.DRAFT && it.targetText.isBlank() }
            .take(limit)
        if (drafts.isEmpty()) return Summary(0, 0, 0, 0)

        val results = BatchTranslationCoordinator(provider).translateBatch(drafts.map { draft ->
            TranslationProvider.Request(
                sourceText = draft.sourceText,
                sourceLocale = draft.sourceLocale,
                targetLocale = draft.targetLocale,
                resourceId = draft.resourceId,
                contextKey = draft.contextKey
            )
        })

        var translated = 0
        var approved = 0
        var failed = 0
        results.forEachIndexed { index, item ->
            val result = item.result
            if (item.outcome != BatchTranslationCoordinator.Outcome.SUCCESS || result == null) {
                failed++
                return@forEachIndexed
            }
            translated++
            val updated = drafts[index].copy(
                targetText = result.translatedText,
                provenance = "PROVIDER:${result.providerId}",
                updatedAtEpochMillis = System.currentTimeMillis()
            )
            val candidate = if (isApprovable(updated, engine)) {
                approved++
                updated.copy(status = TranslationMemoryEngine.Status.APPROVED)
            } else {
                updated
            }
            repository.update(candidate)
        }
        return Summary(drafts.size, translated, approved, failed)
    }

    /** A segment is approved only when its translation passes every ERROR-level TM check. */
    internal fun isApprovable(segment: TranslationMemoryEngine.Segment, engine: TranslationMemoryEngine): Boolean {
        if (segment.targetText.isBlank()) return false
        val candidate = segment.copy(status = TranslationMemoryEngine.Status.APPROVED)
        return engine.validate(listOf(candidate)).none { it.severity == TranslationMemoryEngine.Severity.ERROR }
    }
}
