package com.revanss.app.analysis

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/** Deterministic, provider-independent Translation Memory retrieval. Never rewrites project files. */
open class TranslationMemoryEngine {
    private val resourceQaAnalyzer = ResourceQaAnalyzer()

    enum class Status { DRAFT, APPROVED, REJECTED, SUPERSEDED }
    enum class MatchTier { CONTEXT_EXACT, EXACT, REPETITION, FUZZY }
    enum class Severity { ERROR, WARNING }

    data class Segment(
        val id: String,
        val sourceLocale: String,
        val targetLocale: String,
        val sourceText: String,
        val targetText: String,
        val resourceId: String = "",
        val contextKey: String = "",
        val resourceKind: String = "STRING",
        val placeholderSignature: String = "",
        val markupSignature: String = "",
        val glossaryVersion: Int? = null,
        val status: Status = Status.DRAFT,
        val sourceHash: String = fingerprint(sourceLocale, sourceText),
        val provenance: String = "MANUAL",
        val updatedAtEpochMillis: Long = 0L
    )

    data class Query(
        val sourceLocale: String,
        val targetLocale: String,
        val sourceText: String,
        val resourceId: String = "",
        val contextKey: String = "",
        val resourceKind: String = "STRING",
        val placeholderSignature: String = "",
        val markupSignature: String = "",
        val glossaryVersion: Int? = null
    )

    data class Match(
        val segment: Segment,
        val tier: MatchTier,
        /** Ranking score, not a probability of translation correctness. */
        val score: Int,
        /** Context-exact matches may be prefilled, but this engine never applies them. */
        val safePrefill: Boolean,
        val requiresHumanReview: Boolean = true
    )

    data class ValidationFinding(
        val code: String,
        val severity: Severity,
        val segmentIds: List<String>,
        val message: String
    )

    open fun findMatches(
        query: Query,
        segments: List<Segment>,
        limit: Int = DEFAULT_LIMIT,
        minimumFuzzyScore: Int = DEFAULT_MINIMUM_FUZZY_SCORE
    ): List<Match> {
        require(limit in 1..MAX_LIMIT) { "Candidate limit must be between 1 and $MAX_LIMIT." }
        require(minimumFuzzyScore in 0..100) { "Minimum fuzzy score must be between 0 and 100." }
        if (query.sourceText.isEmpty() || !validLocalePair(query.sourceLocale, query.targetLocale)) {
            return emptyList()
        }

        val sourceLocale = canonicalLocale(query.sourceLocale)
        val targetLocale = canonicalLocale(query.targetLocale)
        val queryText = canonicalText(query.sourceText)
        val queryLength = queryText.codePointCount(0, queryText.length)
        val queryTokens = tokens(queryText)
        val exactSourceCounts = segments.groupingBy { canonicalText(it.sourceText) }.eachCount()

        return segments.asSequence()
            .filter { it.status == Status.APPROVED }
            .filter { canonicalLocale(it.sourceLocale) == sourceLocale }
            .filter { canonicalLocale(it.targetLocale) == targetLocale }
            .filter { it.targetText.isNotBlank() && it.sourceText.isNotEmpty() }
            .filter { query.resourceKind.isBlank() || it.resourceKind.equals(query.resourceKind, ignoreCase = true) }
            .filter {
                if (!query.resourceKind.equals("PLURAL", ignoreCase = true)) {
                    true
                } else {
                    val queryQuantity = pluralQuantity(query.contextKey)
                    queryQuantity != null && pluralQuantity(it.contextKey) == queryQuantity
                }
            }
            .filter { query.placeholderSignature.isBlank() || it.placeholderSignature == query.placeholderSignature }
            .filter { query.markupSignature.isBlank() || it.markupSignature == query.markupSignature }
            .filter { query.glossaryVersion == null || it.glossaryVersion == query.glossaryVersion }
            .mapNotNull { segment ->
                val candidateText = canonicalText(segment.sourceText)
                if (candidateText == queryText) {
                    val contextExact = query.resourceId.isNotBlank() &&
                        query.contextKey.isNotBlank() &&
                        segment.resourceId == query.resourceId &&
                        segment.contextKey == query.contextKey
                    // An exact match on a source text that appears more than once is a
                    // repetition: reuse is ambiguous and must never be prefilled.
                    val repetition = !contextExact && (exactSourceCounts[queryText] ?: 0) > 1
                    Match(
                        segment = segment,
                        tier = when {
                            contextExact -> MatchTier.CONTEXT_EXACT
                            repetition -> MatchTier.REPETITION
                            else -> MatchTier.EXACT
                        },
                        score = 100,
                        safePrefill = contextExact
                    )
                } else {
                    val candidateLength = candidateText.codePointCount(0, candidateText.length)
                    if (queryLength > MAX_FUZZY_CODE_POINTS || candidateLength > MAX_FUZZY_CODE_POINTS) {
                        null
                    } else {
                        val score = similarity(queryText, candidateText, queryTokens)
                        if (score >= minimumFuzzyScore) Match(segment, MatchTier.FUZZY, score, false) else null
                    }
                }
            }
            .sortedWith(
                compareBy<Match>({ it.tier.ordinal })
                    .thenByDescending { it.score }
                    .thenByDescending { it.segment.updatedAtEpochMillis }
                    .thenBy { it.segment.id }
            )
            .take(limit)
            .toList()
    }

    open fun validate(segments: List<Segment>): List<ValidationFinding> {
        val findings = mutableListOf<ValidationFinding>()
        segments.filter { it.id.isBlank() }.forEach {
            findings += ValidationFinding("TM_MISSING_ID", Severity.ERROR, emptyList(),
                "Translation memory segment ID is blank.")
        }
        segments.filter { !validLocalePair(it.sourceLocale, it.targetLocale) }.forEach {
            findings += ValidationFinding("TM_INVALID_LOCALE_PAIR", Severity.ERROR, listOf(it.id),
                "A valid, different source and target locale is required.")
        }
        segments.filter { it.sourceText.isBlank() }.forEach {
            findings += ValidationFinding("TM_MISSING_SOURCE", Severity.ERROR, listOf(it.id),
                "Source text must not be blank.")
        }
        segments.filter { it.status == Status.APPROVED && it.targetText.isBlank() }.forEach {
            findings += ValidationFinding("TM_APPROVED_MISSING_TARGET", Severity.ERROR, listOf(it.id),
                "An approved segment must contain translated text.")
        }
        segments.filter { it.status == Status.APPROVED && it.targetText.isNotBlank() }.forEach { segment ->
            if (placeholderTokens(segment.sourceText) != placeholderTokens(segment.targetText)) {
                findings += ValidationFinding("TM_APPROVED_PLACEHOLDER_MISMATCH", Severity.ERROR, listOf(segment.id),
                    "Approved target placeholders must match the source segment.")
            }
            if (markupTokens(segment.sourceText) != markupTokens(segment.targetText)) {
                findings += ValidationFinding("TM_APPROVED_MARKUP_MISMATCH", Severity.ERROR, listOf(segment.id),
                    "Approved target markup must match the source segment.")
            }
        }
        segments.filter { it.glossaryVersion != null && it.glossaryVersion < 1 }.forEach {
            findings += ValidationFinding("TM_INVALID_GLOSSARY_VERSION", Severity.ERROR, listOf(it.id),
                "Glossary version must be positive when supplied.")
        }
        segments.filter { it.id.isNotBlank() }.groupBy { it.id }
            .filterValues { it.size > 1 }.forEach { (id, duplicates) ->
                findings += ValidationFinding("TM_DUPLICATE_ID", Severity.ERROR,
                    duplicates.map { it.id }.distinct(), "Translation memory segment ID '$id' is duplicated.")
            }
        return findings.distinctBy { it.code to it.segmentIds.sorted().joinToString("|") }
            .sortedWith(compareBy<ValidationFinding>({ it.severity.ordinal }, { it.code },
                { it.segmentIds.joinToString("|") }))
    }

    private fun placeholderTokens(value: String): List<String> =
        resourceQaAnalyzer.placeholderSignature(value)
            .split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun markupTokens(value: String): List<String> =
        MARKUP_TAG.findAll(value).map { it.groupValues[1] }.toList()

    private fun similarity(left: String, right: String, leftTokens: Set<String>): Int {
        val leftPoints = left.codePoints().toArray()
        val rightPoints = right.codePoints().toArray()
        val maxLength = maxOf(leftPoints.size, rightPoints.size)
        if (maxLength == 0) return 100

        var previous = IntArray(rightPoints.size + 1) { it }
        var current = IntArray(rightPoints.size + 1)
        for (i in leftPoints.indices) {
            current[0] = i + 1
            for (j in rightPoints.indices) {
                val substitutionCost = if (leftPoints[i] == rightPoints[j]) 0 else 1
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1,
                    previous[j] + substitutionCost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        val editScore = 1.0 - previous[rightPoints.size].toDouble() / maxLength
        val rightTokens = tokens(right)
        val tokenScore = if (leftTokens.isEmpty() && rightTokens.isEmpty()) 1.0
            else if (leftTokens.isEmpty() || rightTokens.isEmpty()) 0.0
            else 2.0 * leftTokens.intersect(rightTokens).size / (leftTokens.size + rightTokens.size)
        return ((editScore * 0.75 + tokenScore * 0.25) * 100).toInt().coerceIn(0, 100)
    }

    private fun tokens(value: String): Set<String> =
        TOKEN_REGEX.findAll(value.lowercase(Locale.ROOT)).map { it.value }.toSet()

    /** Plural quantity is a semantic dimension: never reuse a different category. */
    private fun pluralQuantity(contextKey: String): String? {
        val parts = contextKey.split(':')
        return parts.lastOrNull()?.takeIf { parts.size >= 3 && it.isNotBlank() }
    }

    private fun canonicalText(value: String): String = Normalizer.normalize(
        value.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC
    )

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    private fun validLocalePair(source: String, target: String): Boolean {
        if (source.isBlank() || target.isBlank()) return false
        val sourceTag = canonicalLocale(source)
        val targetTag = canonicalLocale(target)
        return sourceTag != "und" && targetTag != "und" && sourceTag != targetTag
    }

    companion object {
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 200
        const val DEFAULT_MINIMUM_FUZZY_SCORE = 55
        const val MAX_FUZZY_CODE_POINTS = 512
        private val TOKEN_REGEX = Regex("[\\p{L}\\p{M}\\p{N}]+")
        private val MARKUP_TAG = Regex("""<\s*([A-Za-z_][A-Za-z0-9_.-]*)(?:\s[^<>]*?)?\s*/?>""")

        fun placeholderSignature(value: String): String =
            ResourceQaAnalyzer().placeholderSignature(value)

        fun markupSignature(value: String): String =
            MARKUP_TAG.findAll(value).joinToString("/") { it.groupValues[1] }

        fun fingerprint(locale: String, sourceText: String): String {
            val canonical = Normalizer.normalize(
                sourceText.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC
            )
            val input = "${Locale.forLanguageTag(locale.trim().replace('_', '-')).toLanguageTag()}\u0000$canonical"
            return MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}
