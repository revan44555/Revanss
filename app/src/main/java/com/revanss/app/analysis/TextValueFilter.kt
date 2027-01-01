package com.revanss.app.analysis

/**
 * Decides whether a resource value is human-readable text. Class names, URLs, numbers,
 * identifiers and vector path data are configuration, not UI copy, so they must never be
 * translated, approved or written into a Turkish locale.
 */
object TextValueFilter {
    private val CLASS_OR_PACKAGE = Regex("""^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_$][A-Za-z0-9_$]*)+$""")
    private val PATH_DATA = Regex("""^[MmLlHhVvCcSsQqTtAaZz0-9.,\s+\-]+$""")

    fun isNaturalText(value: String): Boolean {
        val text = value.trim()
        if (text.isEmpty()) return false
        if (text.contains("://") || text.startsWith("www.")) return false
        val letters = text.count { it.isLetter() }
        if (letters < 2) return false
        if (PATH_DATA.matches(text)) return false
        // Single tokens without spaces: reject identifiers, class names, domains and paths.
        if (!text.any { it.isWhitespace() }) {
            if (CLASS_OR_PACKAGE.matches(text)) return false
            if (text.any { it == '_' || it == '/' || it == '@' || it == '.' || it == ':' }) return false
            if (text.zipWithNext().any { (a, b) -> a.isLowerCase() && b.isUpperCase() }) return false
        }
        // Mostly symbols and digits (e.g. "1,5 / 2") are not sentences.
        val nonSpace = text.count { !it.isWhitespace() }
        return letters * 2 >= nonSpace
    }
}
