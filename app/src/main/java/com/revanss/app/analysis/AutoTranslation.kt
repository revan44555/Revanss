package com.revanss.app.analysis

/**
 * Translates pending Turkish drafts with the user's provider, in two stages:
 *
 * 1. A random pilot batch is translated first and checked with the deterministic QA gate.
 * 2. Only if the pilot pass rate meets [PASS_THRESHOLD] does the rest of the run continue.
 *
 * Only resource-table strings are eligible; DEX string-table candidates are library-internal
 * messages. Results are approved only when they pass every ERROR-level TM check. Each run is
 * capped at [LIMIT_PER_RUN] drafts, and progress is reported after every [CHUNK_SIZE] drafts.
 */
object AutoTranslation {
    /** Maximum number of drafts sent to the provider in one automatic run. */
    const val LIMIT_PER_RUN = 200

    /** Size of the pilot batch that must pass QA before the full run continues. */
    const val PILOT_SIZE = 10

    /** Minimum share of pilot results that must pass QA for the run to continue. */
    const val PASS_THRESHOLD = 0.8

    /** Drafts per provider batch; progress is reported between batches. */
    const val CHUNK_SIZE = 10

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

    /**
     * @param onProgress called with (processed, total) after each chunk, for UI feedback.
     */
    suspend fun translateAndApprove(
        repository: TranslationMemoryRepository,
        sourceLocale: String,
        targetLocale: String,
        provider: TranslationProvider,
        engine: TranslationMemoryEngine = TranslationMemoryEngine(),
        limit: Int = LIMIT_PER_RUN,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): Summary {
        val drafts = repository.list(sourceLocale, targetLocale)
            .filter {
                it.status == TranslationMemoryEngine.Status.DRAFT &&
                    it.targetText.isBlank() &&
                    it.provenance.startsWith(RESOURCE_PROVENANCE_PREFIX) &&
                    TextValueFilter.isNaturalText(it.sourceText)
            }
            .take(limit)
        if (drafts.isEmpty()) return Summary(0, 0, 0, 0)

        // Random pilot so the quality check is not biased by database order.
        val pilot = drafts.shuffled().take(PILOT_SIZE)
        val pilotIds = pilot.map { it.id }.toSet()
        val pilotResult = translateSlice(pilot, 0, drafts.size, repository, provider, engine, onProgress)
        val pilotRate = passRate(pilotResult.approved, pilot.size)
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

        val rest = drafts.filterNot { it.id in pilotIds }
        val restResult = translateSlice(rest, PILOT_SIZE, drafts.size, repository, provider, engine, onProgress)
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
        offset: Int,
        total: Int,
        repository: TranslationMemoryRepository,
        provider: TranslationProvider,
        engine: TranslationMemoryEngine,
        onProgress: (Int, Int) -> Unit
    ): Slice {
        var translated = 0
        var approved = 0
        var failed = 0
        var processed = offset
        drafts.chunked(CHUNK_SIZE).forEach { chunk ->
            val results = BatchTranslationCoordinator(provider).translateBatch(chunk.map { draft ->
                TranslationProvider.Request(
                    sourceText = draft.sourceText,
                    sourceLocale = draft.sourceLocale,
                    targetLocale = draft.targetLocale,
                    resourceId = draft.resourceId,
                    contextKey = draft.contextKey
                )
            })
            results.forEachIndexed { index, item ->
                val result = item.result
                if (item.outcome != BatchTranslationCoordinator.Outcome.SUCCESS || result == null) {
                    failed++
                    return@forEachIndexed
                }
                translated++
                val updated = chunk[index].copy(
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
            processed += chunk.size
            onProgress(processed, total)
        }
        return Slice(translated, approved, failed)
    }

    /** A segment is approved only when its translation passes every ERROR-level TM check. */
    internal fun isApprovable(segment: TranslationMemoryEngine.Segment, engine: TranslationMemoryEngine): Boolean {
        if (segment.targetText.isBlank()) return false
        if (TranslationQualityGate.rejectionReasons(segment.sourceText, segment.targetText).isNotEmpty()) return false
        val candidate = segment.copy(status = TranslationMemoryEngine.Status.APPROVED)
        return engine.validate(listOf(candidate)).none { it.severity == TranslationMemoryEngine.Severity.ERROR }
    }
}

/** Share of attempted pilot items that were approved. Zero when nothing was attempted. */
internal fun passRate(approved: Int, attempted: Int): Double =
    if (attempted <= 0) 0.0 else approved.toDouble() / attempted
