package com.revanss.app.analysis

/**
 * Provider-neutral translation contract. Implementations may call a remote AI
 * service or run locally. A provider never approves segments itself. Approval is
 * a separate policy decided by the app (AutoTranslation), which approves only
 * results that pass TranslationQualityGate and the TM validator. Provider
 * credentials must stay off source control.
 */
interface TranslationProvider {
    data class Request(
        val sourceText: String,
        val sourceLocale: String,
        val targetLocale: String,
        val resourceId: String = "",
        val contextKey: String = ""
    )

    data class Result(
        val translatedText: String,
        val providerId: String,
        val requiresHumanReview: Boolean = true
    )

    val providerId: String

    suspend fun translate(request: Request): Result
}

/** Wraps a provider result as an unapproved translation memory draft. */
fun TranslationProvider.Result.toDraftSegment(
    request: TranslationProvider.Request,
    id: String
): TranslationMemoryEngine.Segment = TranslationMemoryEngine.Segment(
    id = id,
    sourceLocale = request.sourceLocale,
    targetLocale = request.targetLocale,
    sourceText = request.sourceText,
    targetText = translatedText,
    resourceId = request.resourceId,
    contextKey = request.contextKey,
    status = TranslationMemoryEngine.Status.DRAFT,
    provenance = "PROVIDER:$providerId",
    updatedAtEpochMillis = System.currentTimeMillis()
)

/**
 * Deterministic dry-run provider for development and tests. It never calls a
 * remote service and never approves segments; the echoed text still requires
 * human review before reuse.
 */
class DryRunTranslationProvider : TranslationProvider {
    override val providerId: String = "dry-run"

    override suspend fun translate(request: TranslationProvider.Request): TranslationProvider.Result {
        require(request.sourceText.isNotBlank()) { "Source text must not be blank." }
        return TranslationProvider.Result(
            translatedText = request.sourceText,
            providerId = providerId,
            requiresHumanReview = true
        )
    }
}
