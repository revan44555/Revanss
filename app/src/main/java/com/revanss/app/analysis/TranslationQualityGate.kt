package com.revanss.app.analysis

/**
 * Deterministic checks that catch common machine-translation failures the TM validator does
 * not see: untranslated output, lost whitespace, technical identifiers altered, runaway length,
 * quote wrapping and reasoning text leaking into the answer. Any reason rejects the result.
 */
object TranslationQualityGate {
    private val TECHNICAL_TOKEN = Regex("""\b[A-Za-z]+(?:[A-Z][A-Za-z0-9]*)+\b|\b[A-Za-z][A-Za-z0-9]*_[A-Za-z0-9_]+\b""")
    /** printf-style (%1$s, %d), brace (${name}, {count}) and Android/HTML markup that must survive translation unchanged. */
    private val PLACEHOLDER = Regex(
        """%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z%]|\$\{[^}]+\}|\{[A-Za-z_][\w.]*\}|</?[A-Za-z][^>]*>"""
    )
    private val CODE_TOKEN_IN_TEXT = Regex("""\b[a-z][a-z0-9]*(?:_[a-z0-9]+)+\b|\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b""")
    private val LEAK_MARKERS = listOf(
        "the user", "translation:", "çeviri:", "here is", "here's", "sure,", "i will", "i'll"
    )

    /** Empty when the translation passes every rule. */
    fun rejectionReasons(source: String, target: String): List<String> {
        val reasons = mutableListOf<String>()
        if (target.isBlank()) return listOf("boş çeviri")

        val normalizedSource = normalize(source)
        if (normalizedSource.isNotEmpty() && normalizedSource == normalize(target)) {
            reasons += "çevrilmemiş"
        }
        val sourceFirst = source.firstOrNull()
        val sourceLast = source.lastOrNull()
        if (sourceFirst != null && sourceLast != null &&
            (sourceFirst.isWhitespace() != target.first().isWhitespace() ||
                sourceLast.isWhitespace() != target.last().isWhitespace())
        ) {
            reasons += "baştaki veya sondaki boşluk değişti"
        }
        if (source.length >= 8 && (target.length > source.length * 3 + 20 || target.length * 4 < source.length)) {
            reasons += "uzunluk beklenmedik biçimde değişti"
        }
        if ((target.startsWith('"') || target.startsWith('“')) &&
            !(source.startsWith('"') || source.startsWith('“'))
        ) {
            reasons += "tırnak işareti eklendi"
        }
        val lowerTarget = target.lowercase()
        LEAK_MARKERS.firstOrNull { lowerTarget.contains(it) && !source.lowercase().contains(it) }?.let {
            reasons += "açıklama sızdı: \"$it\""
        }
        TECHNICAL_TOKEN.findAll(source).map { it.value }.distinct().forEach { token ->
            if (!target.contains(token)) reasons += "teknik terim değişti: $token"
        }
        // Placeholders and markup must match exactly (same values, same count). Losing %1$s or {count} breaks the game at runtime.
        val sourcePlaceholders = PLACEHOLDER.findAll(source).map { it.value }.sorted().toList()
        val targetPlaceholders = PLACEHOLDER.findAll(target).map { it.value }.sorted().toList()
        if (sourcePlaceholders != targetPlaceholders) {
            val missing = sourcePlaceholders.toMutableList().apply { targetPlaceholders.forEach { remove(it) } }
            val added = targetPlaceholders.toMutableList().apply { sourcePlaceholders.forEach { remove(it) } }
            missing.forEach { reasons += "yer tutucu kayboldu: $it" }
            added.forEach { reasons += "yeni yer tutucu eklendi: $it" }
        }
        // Code-style identifiers that the model invented (e.g. "generate_error_reason:") are never valid Turkish copy.
        CODE_TOKEN_IN_TEXT.findAll(target).map { it.value }.distinct().forEach { token ->
            if (!source.contains(token)) reasons += "kod belirteci sızdı: $token"
        }
        return reasons
    }

    private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }
}
