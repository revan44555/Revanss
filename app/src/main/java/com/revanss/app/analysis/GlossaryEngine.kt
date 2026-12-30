package com.revanss.app.analysis

import java.text.Normalizer
import java.util.Locale

/**
 * Deterministic, provider-independent glossary validation and QA.
 *
 * This engine reports terminology issues; it never rewrites translated text.
 */
class GlossaryEngine {
    enum class Status { DRAFT, APPROVED, REJECTED }
    enum class Severity { ERROR, WARNING, INFO }

    data class Entry(
        val id: String,
        val sourceLocale: String,
        val targetLocale: String,
        val sourceTerm: String,
        val targetTerm: String,
        val category: String = "GENERAL",
        val definition: String = "",
        val context: String = "",
        val preserveAsIs: Boolean = false,
        val grammaticalNotes: String = "",
        val forbiddenVariants: List<String> = emptyList(),
        val caseSensitive: Boolean = false,
        val status: Status = Status.DRAFT,
        val version: Int = 1
    )

    data class ValidationFinding(
        val code: String,
        val severity: Severity,
        val entryIds: List<String>,
        val message: String
    )

    data class Finding(
        val code: String,
        val severity: Severity,
        val entryId: String,
        val sourceTerm: String,
        val targetTerm: String,
        val message: String
    )

    /** Checks entry integrity and conflicting approved terms for each locale pair. */
    fun validate(entries: List<Entry>): List<ValidationFinding> {
        val findings = mutableListOf<ValidationFinding>()

        entries.filter { it.id.isBlank() }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_MISSING_ID", Severity.ERROR, emptyList(),
                "Glossary entry has a blank ID."
            )
        }
        entries.filter { it.sourceLocale.isBlank() || it.targetLocale.isBlank() }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_MISSING_LOCALE", Severity.ERROR, listOf(it.id),
                "Both source and target locales are required."
            )
        }
        entries.filter { it.sourceTerm.isBlank() }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_MISSING_SOURCE_TERM", Severity.ERROR, listOf(it.id),
                "Source term must not be blank."
            )
        }
        entries.filter { !it.preserveAsIs && it.targetTerm.isBlank() }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_MISSING_TARGET_TERM", Severity.ERROR, listOf(it.id),
                "Target term is required unless the term is preserved as-is."
            )
        }
        entries.filter { it.version < 1 }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_INVALID_VERSION", Severity.ERROR, listOf(it.id),
                "Glossary version must be at least 1."
            )
        }
        entries.filter {
            it.sourceLocale.isNotBlank() && it.targetLocale.isNotBlank() &&
                canonicalLocale(it.sourceLocale) == canonicalLocale(it.targetLocale)
        }.forEach {
            findings += ValidationFinding(
                "GLOSSARY_IDENTICAL_LOCALES", Severity.ERROR, listOf(it.id),
                "Source and target locales must be different."
            )
        }

        entries.filter { it.id.isNotBlank() }.groupBy { it.id }
            .filterValues { it.size > 1 }.forEach { (id, duplicates) ->
                findings += ValidationFinding(
                    "GLOSSARY_DUPLICATE_ID", Severity.ERROR, duplicates.map { it.id }.distinct(),
                    "Glossary entry ID '$id' is used more than once."
                )
            }

        entries.filter {
            it.status == Status.APPROVED &&
                it.sourceTerm.isNotBlank() &&
                it.sourceLocale.isNotBlank() &&
                it.targetLocale.isNotBlank()
        }.groupBy { entry ->
            val term = normalize(entry.sourceTerm, entry.sourceLocale, entry.caseSensitive)
            listOf(canonicalLocale(entry.sourceLocale), canonicalLocale(entry.targetLocale),
                if (entry.caseSensitive) "case:$term" else "fold:$term")
        }.filterValues { it.size > 1 }.forEach { (_, group) ->
            val targets = group.map {
                normalize(it.targetTerm, it.targetLocale, it.caseSensitive)
            }.distinct()
            val code = if (targets.size > 1) "GLOSSARY_CONFLICT" else "GLOSSARY_DUPLICATE_ENTRY"
            val severity = if (targets.size > 1) Severity.ERROR else Severity.WARNING
            findings += ValidationFinding(
                code, severity, group.map { it.id }.sorted(),
                if (targets.size > 1) {
                    "The same approved source term has conflicting target terms for this locale pair."
                } else {
                    "The same approved term is defined more than once for this locale pair."
                }
            )
        }

        return findings.distinctBy { listOf(it.code, it.entryIds.sorted().joinToString("|")) }
            .sortedWith(compareBy<ValidationFinding>({ it.severity.ordinal }, { it.code },
                { it.entryIds.joinToString("|") }))
    }

    /**
     * Checks a source/translation pair against approved glossary rules.
     * Drafts are informational only when includeDrafts is explicitly enabled.
     */
    fun analyze(
        sourceText: String,
        translatedText: String,
        entries: List<Entry>,
        sourceLocale: String,
        targetLocale: String,
        includeDrafts: Boolean = false
    ): List<Finding> {
        if (sourceText.isBlank()) return emptyList()
        val findings = mutableListOf<Finding>()

        entries.asSequence()
            .filter { canonicalLocale(it.sourceLocale) == canonicalLocale(sourceLocale) }
            .filter { canonicalLocale(it.targetLocale) == canonicalLocale(targetLocale) }
            .filter { it.sourceTerm.isNotBlank() }
            .filter { it.status == Status.APPROVED || (includeDrafts && it.status == Status.DRAFT) }
            .sortedBy { it.id }
            .forEach { entry ->
                val sourceFound = containsTerm(
                    sourceText, entry.sourceTerm, sourceLocale, entry.caseSensitive
                )
                if (!sourceFound) return@forEach

                if (entry.status == Status.DRAFT) {
                    findings += Finding(
                        "UNAPPROVED_TERM", Severity.INFO, entry.id, entry.sourceTerm, entry.targetTerm,
                        "A matching glossary term is still a draft and is not enforced."
                    )
                    return@forEach
                }

                if (entry.preserveAsIs) {
                    if (!containsTerm(translatedText, entry.sourceTerm, targetLocale, entry.caseSensitive)) {
                        findings += Finding(
                            "PRESERVE_AS_IS_VIOLATION", Severity.ERROR, entry.id,
                            entry.sourceTerm, entry.sourceTerm,
                            "This term must remain unchanged in the translated text."
                        )
                    }
                } else if (entry.targetTerm.isNotBlank() &&
                    !containsTerm(translatedText, entry.targetTerm, targetLocale, entry.caseSensitive)
                ) {
                    findings += Finding(
                        "MISSING_APPROVED_TERM", Severity.WARNING, entry.id,
                        entry.sourceTerm, entry.targetTerm,
                        "The approved glossary equivalent is missing from the translated text."
                    )
                }

                entry.forbiddenVariants.filter { it.isNotBlank() }.forEach { variant ->
                    if (containsTerm(translatedText, variant, targetLocale, entry.caseSensitive)) {
                        findings += Finding(
                            "FORBIDDEN_VARIANT", Severity.ERROR, entry.id,
                            entry.sourceTerm, variant,
                            "A prohibited translation variant appears in the translated text."
                        )
                    }
                }
            }

        return findings.distinctBy { listOf(it.code, it.entryId, it.targetTerm) }
            .sortedWith(compareBy<Finding>({ it.severity.ordinal }, { it.code }, { it.entryId }))
    }

    private fun containsTerm(text: String, term: String, localeTag: String, caseSensitive: Boolean): Boolean {
        if (term.isEmpty() || text.isEmpty()) return false
        val haystack = normalize(text, localeTag, caseSensitive)
        val needle = normalize(term, localeTag, caseSensitive)
        var start = haystack.indexOf(needle)
        while (start >= 0) {
            val end = start + needle.length
            val leftBoundary = start == 0 || !isWordCodePoint(haystack.codePointBefore(start))
            val rightBoundary = end == haystack.length || !isWordCodePoint(haystack.codePointAt(end))
            if (leftBoundary && rightBoundary) return true
            start = haystack.indexOf(needle, start + 1)
        }
        return false
    }

    /** Canonicalizes equivalent BCP-47 spellings such as en_US and en-US. */
    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    private fun normalize(value: String, localeTag: String, caseSensitive: Boolean): String {
        val canonical = Normalizer.normalize(value, Normalizer.Form.NFC)
        if (caseSensitive) return canonical
        val locale = Locale.forLanguageTag(canonicalLocale(localeTag.ifBlank { "und" }))
        return Normalizer.normalize(canonical.lowercase(locale), Normalizer.Form.NFC)
    }

    /** Letters, digits, combining marks and underscore continue a glossary word. */
    private fun isWordCodePoint(codePoint: Int): Boolean {
        return Character.isLetterOrDigit(codePoint) ||
            Character.getType(codePoint) == Character.NON_SPACING_MARK.toInt() ||
            Character.getType(codePoint) == Character.COMBINING_SPACING_MARK.toInt() ||
            Character.getType(codePoint) == Character.ENCLOSING_MARK.toInt() ||
            codePoint == '_'.code
    }
}
