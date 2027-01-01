package com.revanss.app.analysis

/**
 * Translates pending Turkish drafts with the user's provider, in two stages:
 *
 * 1. A small pilot batch is translated first and checked with the deterministic QA gate.
 * 2. Only if the pilot pass rate meets [PASS_THRESHOLD] does the rest of the run continue.
 *
 * Results are approved only when they pass every ERROR-level TM check. Each run is capped at
 * [LIMIT_PER_RUN] drafts so a large scan cannot issue an unbounded number of requests.
 */
object AutoTranslation {
    /** Maximum number of drafts sent to the provider in one automatic run. */
    const val LIMIT_PER_RUN = 200

    /** Size of the pilot batch that must pass QA before the full run continues. */
    const val PILOT_SIZE = 10

    /** Minimum share of pilot results that must pass QA for the run to continue. */
    const val PASS_THRESHOLD = 0.8

    /** Provenance written by ScanToTranslationMemoryMapper for resource-table entries. */
    internal const val RESOURCE_PROVENANCE_PREFIX = "PROJECT_SCAN:"

    data class Summary(
        val attempted: Int,
        val translated: Int,
        val approved: Int,
        val failed: Int,
        val pilotPassRate: Double? = null,
        val aborted: Boolean = false
    )

    private data class Slice(val translated: Int, val approved: Int, val failed: Int)

    suspend fun translateAndApprove(
        repository: TranslationMemoryRepository,
        sourceLocale: String,
        targetLocale: String,
        provider: TranslationProvider,
        engine: TranslationMemoryEngine = TranslationMemoryEngine(),
        limit: Int = LIMIT_PER_RUN
    ): Summary {
        // Only resource strings are translated automatically. DEX string-table candidates are
        // mostly library-internal messages ("Request failed with status code ...") and are
        // reviewed by hand, if at all.
        val drafts = repository.list(sourceLocale, targetLocale)
            .filter {
                it.status == TranslationMemoryEngine.Status.DRAFT &&
                    it.targetText.isBlank() &&
                    it.provenance.startsWith(RESOURCE_PROVENANCE_PREFIX)
            }
            .take(limit)
        if (drafts.isEmpty()) return Summary(0, 0, 0, 0)

        val pilot = drafts.take(PILOT_SIZE)
        val pilotResult = translateSlice(pilot, repository, provider, engine)
        val pilotRate = pilotResult.approved.toDouble() / pilot.size
        if (pilotRate < PASS_THRESHOLD) {
            return Summary(
                attempted = pilot.size,
                translated = pilotResult.translated,
                approved = pilotResult.approved,
                failed = pilotResult.failed,
                pilotPassRate = pilotRate,
                aborted = true
            )
        }

        val rest = drafts.drop(PILOT_SIZE)
        val restResult = translateSlice(rest, repository, provider, engine)
        return Summary(
            attempted = drafts.size,
            translated = pilotResult.translated + restResult.translated,
            approved = pilotResult.approved + restResult.approved,
            failed = pilotResult.failed + restResult.failed,
            pilotPassRate = pilotRate,
            aborted = false
        )
    }

    private suspend fun translateSlice(
        drafts: List<TranslationMemoryEngine.Segment>,
        repository: TranslationMemoryRepository,
        provider: TranslationProvider,
        engine: TranslationMemoryEngine
    ): Slice {
        if (drafts.isEmpty()) return Slice(0, 0, 0)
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
        return Slice(translated, approved, failed)
    }

    /** A segment is approved only when its translation passes every ERROR-level TM check. */
    internal fun isApprovable(segment: TranslationMemoryEngine.Segment, engine: TranslationMemoryEngine): Boolean {
        if (segment.targetText.isBlank()) return false
        val candidate = segment.copy(status = TranslationMemoryEngine.Status.APPROVED)
        return engine.validate(listOf(candidate)).none { it.severity == TranslationMemoryEngine.Severity.ERROR }
    }
}
