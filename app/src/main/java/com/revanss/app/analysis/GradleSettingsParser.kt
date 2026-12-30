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

        KOTLIN_INCLUDE.findAll(script).forEach { match ->
            QUOTED_PATH.findAll(match.groupValues[1]).forEach { quoted ->
                normalizeModule(quoted.groupValues[1])?.let(modules::add)
            }
        }
        GROOVY_INCLUDE.findAll(script).forEach { match ->
            QUOTED_PATH.findAll(match.groupValues[1]).forEach { quoted ->
                normalizeModule(quoted.groupValues[1])?.let(modules::add)
            }
        }

        val directories = linkedMapOf<String, String>()
        PROJECT_DIR.findAll(script).forEach { match ->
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
        if (candidate.split(':').drop(1).any { it.isBlank() || it == "." || it == ".." }) return null
        return candidate
    }

    private fun normalizeDirectory(value: String): String? {
        val candidate = value.trim().replace('\\', '/').trim('/')
        if (candidate.isBlank() || candidate.startsWith('/') ||
            candidate.split('/').any { it.isBlank() || it == "." || it == ".." }
        ) return null
        return candidate
    }

    private fun stripComments(source: String): String =
        source.replace(BLOCK_COMMENT, "").replace(LINE_COMMENT, "")

    private companion object {
        val KOTLIN_INCLUDE = Regex("""(?m)\binclude\s*\(([^)]*)\)""")
        val GROOVY_INCLUDE = Regex("""(?m)\binclude\s+((?:['"][^'"]+['"]\s*,?\s*)+)""")
        val QUOTED_PATH = Regex("""["'](:[^"']+)["']""")
        val PROJECT_DIR = Regex(
            """(?m)project\s*\(\s*["'](:[^"']+)["']\s*\)\s*\.projectDir\s*=\s*file\s*\(\s*["']([^"']+)["']\s*\)"""
        )
        val BLOCK_COMMENT = Regex("""(?s)/\*.*?\*/""")
        val LINE_COMMENT = Regex("""(?m)^\s*//.*$""")
    }
}
