package com.revanss.app.analysis

/**
 * Extracts declarative project includes from common Groovy and Kotlin settings scripts.
 * This is intentionally a bounded static parser, not a Gradle script evaluator.
 */
class GradleSettingsParser {
    data class Result(
        val modules: List<String>,
        val projectDirectories: Map<String, String>
    )

    fun parse(source: String): Result {
        val script = stripComments(source)
        val modules = linkedSetOf<String>()
        modules += ":"

        KOTLIN_INCLUDE.findAll(script)
            .filterNot { isInsideString(script, it.range.first) }
            .forEach { match ->
                QUOTED_PATH.findAll(match.groupValues[1]).forEach { quoted ->
                    normalizeModule(quoted.groupValues[1])?.let(modules::add)
                }
            }
        GROOVY_INCLUDE.findAll(script)
            .filterNot { isInsideString(script, it.range.first) }
            .forEach { match ->
                QUOTED_PATH.findAll(match.groupValues[1]).forEach { quoted ->
                    normalizeModule(quoted.groupValues[1])?.let(modules::add)
                }
            }

        val directories = linkedMapOf<String, String>()
        PROJECT_DIR.findAll(script)
            .filterNot { isInsideString(script, it.range.first) }
            .forEach { match ->
                val module = normalizeModule(match.groupValues[1]) ?: return@forEach
                val directory = normalizeDirectory(match.groupValues[2]) ?: return@forEach
                modules += module
                directories[module] = directory
            }

        return Result(modules.toList().sorted(), directories.toSortedMap())
    }

    private fun normalizeModule(value: String): String? {
        val candidate = value.trim()
        if (!candidate.startsWith(":") || candidate == ":" || candidate.endsWith(":")) return null
        if (candidate.contains('/') || candidate.contains('\\') || candidate.any(Char::isWhitespace)) return null
        if (candidate.split(':').drop(1).any { it.isBlank() || it == "." || it == ".." }) return null
        return candidate
    }

    private fun normalizeDirectory(value: String): String? {
        val raw = value.trim().replace('\\', '/')
        if (raw.isBlank() || raw.startsWith('/') || Regex("^[A-Za-z]:").containsMatchIn(raw)) return null
        val candidate = raw.trimEnd('/')
        if (candidate.isBlank() ||
            candidate.split('/').any { it.isBlank() || it == "." || it == ".." }
        ) return null
        return candidate
    }

    /** True when the character at [position] is inside an ordinary quoted literal. */
    private fun isInsideString(source: String, position: Int): Boolean {
        var index = 0
        var quote: Char? = null
        while (index < position) {
            val current = source[index]
            if (quote != null) {
                if (current == '\\' && index + 1 < position) {
                    index += 2
                    continue
                }
                if (current == quote) quote = null
                index++
                continue
            }
            if (current == '\'' || current == '"') quote = current
            index++
        }
        return quote != null
    }

    /**
     * Removes Groovy/Kotlin comments without treating comment markers inside quoted
     * strings as comments. Newlines are retained so line-oriented patterns keep working.
     */
    private fun stripComments(source: String): String {
        val output = StringBuilder(source.length)
        var index = 0
        var quote: Char? = null
        var tripleQuoted = false

        while (index < source.length) {
            val current = source[index]
            if (quote != null) {
                if (current == '\\' && !tripleQuoted && index + 1 < source.length) {
                    output.append(current).append(source[index + 1])
                    index += 2
                    continue
                }
                if (tripleQuoted && index + 2 < source.length &&
                    source[index] == quote && source[index + 1] == quote && source[index + 2] == quote
                ) {
                    output.append("   ")
                    index += 3
                    quote = null
                    tripleQuoted = false
                    continue
                }
                output.append(if (tripleQuoted && current != '\n') ' ' else current)
                if (!tripleQuoted && current == quote) quote = null
                index++
                continue
            }

            if ((current == '\'' || current == '"') && index + 2 < source.length &&
                source[index + 1] == current && source[index + 2] == current
            ) {
                quote = current
                tripleQuoted = true
                output.append("   ")
                index += 3
                continue
            }
            if (current == '\'' || current == '"') {
                quote = current
                output.append(current)
                index++
                continue
            }
            if (current == '/' && index + 1 < source.length && source[index + 1] == '/') {
                while (index < source.length && source[index] != '\n') {
                    output.append(' ')
                    index++
                }
                continue
            }
            if (current == '/' && index + 1 < source.length && source[index + 1] == '*') {
                output.append("  ")
                index += 2
                while (index < source.length) {
                    if (index + 1 < source.length && source[index] == '*' && source[index + 1] == '/') {
                        output.append("  ")
                        index += 2
                        break
                    }
                    val skipped = source[index++]
                    output.append(if (skipped == '\n') '\n' else ' ')
                }
                continue
            }
            output.append(current)
            index++
        }
        return output.toString()
    }

    private companion object {
        val KOTLIN_INCLUDE = Regex("""(?m)\binclude\s*\(([^)]*)\)""")
        val GROOVY_INCLUDE = Regex("""(?m)\binclude\s+((?:['"][^'"]+['"]\s*,?\s*)+)""")
        val QUOTED_PATH = Regex("""["'](:[^"']+)["']""")
        val PROJECT_DIR = Regex(
            """(?m)project\s*\(\s*["'](:[^"']+)["']\s*\)\s*\.projectDir\s*=\s*file\s*\(\s*["']([^"']+)["']\s*\)"""
        )
    }
}
