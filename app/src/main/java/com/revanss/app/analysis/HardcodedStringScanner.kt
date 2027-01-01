package com.revanss.app.analysis

/**
 * Best-effort detector for obvious UI string literals. It never evaluates or rewrites source code.
 * Results are candidates for human review, not proof that a value needs translation.
 */
class HardcodedStringScanner {
    data class Candidate(
        val path: String,
        val line: Int,
        val attribute: String,
        val value: String,
        val confidence: Confidence,
        val classification: Classification,
        val reason: String,
        val protectedTokens: List<String> = emptyList()
    )

    enum class Confidence { HIGH, MEDIUM }
    enum class Classification { TRANSLATABLE, PROTECTED, TECHNICAL, DUPLICATE, UNCERTAIN }

    fun scan(path: String, source: String): List<Candidate> {
        val extension = path.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "xml" -> scanXml(path, source)
            "kt", "kts", "java" -> scanCode(path, source)
            else -> emptyList()
        }
    }

    private fun scanXml(path: String, source: String): List<Candidate> {
        val result = mutableListOf<Candidate>()
        val attributePattern = Regex(
            """\bandroid:(text|hint|contentDescription)\s*=\s*"([^"]*)""""
        )
        linesWithoutCommentBodies(source, xml = true).forEachIndexed { index, line ->
            attributePattern.findAll(line).forEach { match ->
                val value = match.groupValues[2].trim()
                if (isLiteralCandidate(value)) {
                    result += Candidate(
                        path = path,
                        line = index + 1,
                        attribute = "android:${match.groupValues[1]}",
                        value = value,
                        confidence = Confidence.HIGH,
                        classification = classify(value),
                        reason = "Literal Android UI attribute",
                        protectedTokens = extractProtectedTokens(value)
                    )
                }
            }
        }
        return result
    }

    private fun scanCode(path: String, source: String): List<Candidate> {
        val result = mutableListOf<Candidate>()
        val patterns = listOf(
            "setText call" to Regex("""\bsetText\s*\(\s*"((?:\\.|[^"\\])*)""""),
            "setHint call" to Regex("""\bsetHint\s*\(\s*"((?:\\.|[^"\\])*)""""),
            "contentDescription assignment" to Regex("""\bcontentDescription\s*=\s*"((?:\\.|[^"\\])*)""""),
            "text property assignment" to Regex("""\.text\s*=\s*"((?:\\.|[^"\\])*)"""")
        )
        val sanitizedLines = linesWithoutCommentBodies(source, xml = false)
        sanitizedLines.forEachIndexed { index, line ->
            patterns.forEach { (label, pattern) ->
                pattern.findAll(line).forEach { match ->
                    val value = match.groupValues[1].trim()
                    if (isLiteralCandidate(value)) {
                        result += Candidate(
                            path = path,
                            line = index + 1,
                            attribute = label,
                            value = value,
                            confidence = if (label == "Compose Text" || label == "setText call") {
                                Confidence.HIGH
                            } else {
                                Confidence.MEDIUM
                            },
                            classification = classify(value),
                            reason = "String literal passed to a common UI text sink",
                            protectedTokens = extractProtectedTokens(value)
                        )
                    }
                }
            }
        }
        val sanitizedSource = sanitizedLines.joinToString("\n")
        val composeArgumentPatterns = listOf(
            Regex(
                """\b(?:Text|BasicText)\s*\(\s*"((?:\\.|[^"\\])*)"""",
                setOf(RegexOption.DOT_MATCHES_ALL)
            ) to "String literal passed as a positional Compose text argument",
            Regex(
                """\b(?:Text|BasicText)\s*\((?:[^()]|\([^()]*\))*?\btext\s*=\s*"((?:\\.|[^"\\])*)"""",
                setOf(RegexOption.DOT_MATCHES_ALL)
            ) to "String literal passed to a named Compose text argument"
        )
        composeArgumentPatterns.forEach { (pattern, reason) ->
            pattern.findAll(sanitizedSource).forEach { match ->
                val value = match.groupValues[1].trim()
                if (isLiteralCandidate(value)) {
                    val valueStart = match.groups[1]?.range?.first ?: match.range.first
                    val line = 1 + sanitizedSource.substring(0, valueStart).count { it == '\n' }
                    result += Candidate(
                        path = path,
                        line = line,
                        attribute = "Compose Text",
                        value = value,
                        confidence = Confidence.HIGH,
                        classification = classify(value),
                        reason = reason,
                        protectedTokens = extractProtectedTokens(value)
                    )
                }
            }
        }
        return result.distinctBy { Triple(it.line, it.attribute, it.value) }.sortedBy { it.line }
    }

    /** Removes full-line XML/Kotlin/Java comment bodies while preserving line numbers. */
    private fun linesWithoutCommentBodies(source: String, xml: Boolean): List<String> {
        var inBlockComment = false
        return source.lineSequence().map { line ->
            val trimmed = line.trimStart()
            if (xml) {
                if (inBlockComment) {
                    if (line.contains("-->")) inBlockComment = false
                    ""
                } else if (trimmed.startsWith("<!--")) {
                    inBlockComment = !line.contains("-->")
                    ""
                } else {
                    line
                }
            } else {
                when {
                    inBlockComment -> {
                        if (line.contains("*/")) inBlockComment = false
                        ""
                    }
                    trimmed.startsWith("/*") -> {
                        inBlockComment = !line.contains("*/")
                        ""
                    }
                    trimmed.startsWith("//") -> ""
                    else -> line
                }
            }
        }.toList()
    }

    /** Exposed for manifest mapping of DEX string-table candidates. */
    internal fun classifyValue(value: String): Classification = classify(value)

    /** Exposed for manifest mapping of DEX string-table candidates. */
    internal fun protectedTokens(value: String): List<String> = extractProtectedTokens(value)

    /** Extracts formatting and interpolation markers that translation must preserve verbatim. */
    private fun extractProtectedTokens(value: String): List<String> =
        PROTECTED_TOKEN.findAll(value).map { it.value }.toList()

    private fun classify(value: String): Classification {
        val trimmed = value.trim()
        if (PROTECTED_WHOLE.matches(trimmed)) return Classification.PROTECTED
        if (URL_LIKE.containsMatchIn(trimmed) ||
            EMAIL_LIKE.matches(trimmed) ||
            PATH_LIKE.containsMatchIn(trimmed)
        ) return Classification.TECHNICAL
        // DEX string tables are mostly code: descriptors, class and member names, paths.
        // Values carrying protected tokens (%1$s, ${name}, {count}) are user-facing text with
        // placeholders, so the code-shape rules must not reclassify them.
        if (!PROTECTED_TOKEN.containsMatchIn(trimmed)) {
            if (CODE_CHARS.containsMatchIn(trimmed)) return Classification.TECHNICAL
            if (!trimmed.any { it.isWhitespace() }) {
                if (trimmed.contains('_') || CAMEL_CASE.containsMatchIn(trimmed)) return Classification.TECHNICAL
                if (trimmed.first().isLowerCase()) return Classification.UNCERTAIN
            }
        }
        if (trimmed.length <= 2 || UPPER_IDENTIFIER.matches(trimmed)) {
            return Classification.UNCERTAIN
        }
        return Classification.TRANSLATABLE
    }

    private fun isLiteralCandidate(value: String): Boolean {
        if (value.isBlank()) return false
        if (value.startsWith("@") || value.startsWith("?") || value.startsWith("@{")) return false
        if (value.startsWith("\\u") && value.length <= 6) return false
        if (NUMERIC_OR_PUNCT.matches(value)) return false
        return true
    }

    private companion object {
        val PROTECTED_TOKEN = Regex("""%(?:\d+\$)?[a-zA-Z]|\$\{[^}]+\}|\{[A-Za-z_][\w.]*\}""")
        val PROTECTED_WHOLE = Regex("""^(?:%\d+\$[a-zA-Z]|\$\{[^}]+\}|\{[A-Za-z_][\w.]*\})$""")
        val URL_LIKE = Regex("""(?i)^(?:https?://|www\.)\S+$""")
        val EMAIL_LIKE = Regex("""^[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}$""")
        val PATH_LIKE = Regex("""^(?:[A-Za-z]:[/\\]|/|\.{1,2}[/\\])""")
        val UPPER_IDENTIFIER = Regex("^[A-Z0-9_]+$")
        val CODE_CHARS = Regex("[/;$\\\\{}<>=#@()\\[\\]]")
        val CAMEL_CASE = Regex("[a-z][A-Z]")
        val NUMERIC_OR_PUNCT = Regex("^[\\d\\s.,:%+*/()_-]+$")
    }
}
