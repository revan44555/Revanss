package com.revanss.app.analysis

/**
 * Deterministic review flagging for scanned strings. The engine only reports
 * strings that need human attention; it never rewrites or approves content.
 *
 * Rules:
 * - LOW_CONFIDENCE: a DEX source-string candidate whose detector confidence is
 *   not HIGH.
 * - AMBIGUOUS: a candidate classified as DUPLICATE, meaning the same text is
 *   shared by multiple call sites and needs context to translate safely.
 * - LORE_SENSITIVE: text containing a protected glossary term (approved or
 *   preserve-as-is entries) or a user-supplied lore lexicon token.
 */
class ReviewFlagEngine {
    enum class FlagKind { AMBIGUOUS, LORE_SENSITIVE, LOW_CONFIDENCE }

    data class ReviewFlag(
        val kind: FlagKind,
        val resourceId: String,
        val sourceText: String,
        val reason: String
    )

    /**
     * @param glossary approved/protected terminology for the active locale pair
     * @param loreLexicon additional user-approved lore tokens (character names,
     *        items, places) that must always be reviewed before translation
     */
    fun flag(
        manifest: ScanManifest,
        glossary: List<GlossaryEngine.Entry> = emptyList(),
        loreLexicon: List<String> = emptyList()
    ): List<ReviewFlag> {
        val flags = mutableListOf<ReviewFlag>()

        manifest.sourceStrings.forEach { item ->
            if (!item.confidence.equals("HIGH", ignoreCase = true)) {
                flags += ReviewFlag(
                    kind = FlagKind.LOW_CONFIDENCE,
                    resourceId = item.id,
                    sourceText = item.value,
                    reason = "Detector confidence is ${item.confidence}."
                )
            }
            if (item.classification.equals("DUPLICATE", ignoreCase = true)) {
                flags += ReviewFlag(
                    kind = FlagKind.AMBIGUOUS,
                    resourceId = item.id,
                    sourceText = item.value,
                    reason = "Text is shared by multiple call sites; context is required."
                )
            }
        }

        val protectedTerms = glossary.filter {
            it.sourceTerm.isNotBlank() &&
                (it.preserveAsIs || it.status == GlossaryEngine.Status.APPROVED)
        }
        manifest.resources.forEach { resource ->
            protectedTerms.forEach { entry ->
                if (containsTerm(resource.value, entry)) {
                    flags += ReviewFlag(
                        kind = FlagKind.LORE_SENSITIVE,
                        resourceId = resource.id,
                        sourceText = resource.value,
                        reason = "Contains protected glossary term '${entry.sourceTerm}' (${entry.id})."
                    )
                }
            }
            loreLexicon.filter { it.isNotBlank() }.forEach { token ->
                if (containsToken(resource.value, token)) {
                    flags += ReviewFlag(
                        kind = FlagKind.LORE_SENSITIVE,
                        resourceId = resource.id,
                        sourceText = resource.value,
                        reason = "Contains lore lexicon token '$token'."
                    )
                }
            }
        }

        return flags.sortedWith(compareBy<ReviewFlag> { it.kind.ordinal }.thenBy { it.resourceId })
    }

    private fun containsTerm(text: String, entry: GlossaryEngine.Entry): Boolean =
        if (entry.caseSensitive) text.contains(entry.sourceTerm)
        else text.contains(entry.sourceTerm, ignoreCase = true)

    /** Lexicon tokens are user-approved exact terms and match case-sensitively. */
    private fun containsToken(text: String, token: String): Boolean =
        text.contains(token)
}
