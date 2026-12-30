package com.revanss.app.analysis

/**
 * Extracts common Android build versions from Gradle metadata without executing build scripts.
 * Values are best-effort hints: arbitrary Gradle expressions are intentionally not evaluated.
 */
class AndroidBuildConfigParser {
    data class Result(
        val gradleVersion: String?,
        val androidGradlePluginVersion: String?,
        val kotlinVersion: String?,
        val compileSdk: String?,
        val minSdk: String?,
        val targetSdk: String?
    )

    fun parse(files: Map<String, String>): Result {
        val ordered = files.toSortedMap()
        val wrapper = ordered.entries.firstOrNull {
            it.key.substringAfterLast('/') == "gradle-wrapper.properties"
        }?.value.orEmpty()
        val catalogs = ordered.filterKeys { it.endsWith("libs.versions.toml") }.values.joinToString("\n")
        val scripts = stripComments(ordered.filterKeys {
            it.endsWith(".gradle") || it.endsWith(".gradle.kts")
        }.values.joinToString("\n"))

        val gradleVersion = capture(
            wrapper,
            Regex("""distributionUrl\s*=\s*[^\r\n]*gradle-([0-9][A-Za-z0-9.+-]*)-(?:bin|all)\.zip""")
        )
        val agpFromCatalog = capture(
            catalogs,
            Regex("""(?m)^\s*agp\s*=\s*["']([^"']+)["']""")
        )
        val kotlinFromCatalog = capture(
            catalogs,
            Regex("""(?m)^\s*kotlin\s*=\s*["']([^"']+)["']""")
        )
        val agp = agpFromCatalog ?: firstCapture(
            scripts,
            listOf(
                Regex("""com\.android\.tools\.build:gradle:([0-9][A-Za-z0-9.+-]*)"""),
                Regex("""id\s*\(\s*["']com\.android\.(?:application|library)["']\s*\)\s*version\s*["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""id\s+["']com\.android\.(?:application|library)["']\s+version\s+["']([0-9][A-Za-z0-9.+-]*)["']""")
            )
        )
        val kotlin = kotlinFromCatalog ?: firstCapture(
            scripts,
            listOf(
                Regex("""id\s*\(\s*["']org\.jetbrains\.kotlin\.(?:android|jvm)["']\s*\)\s*version\s*["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""id\s+["']org\.jetbrains\.kotlin\.(?:android|jvm)["']\s+version\s+["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""kotlin\s*\(\s*["'](?:android|jvm)["']\s*\)\s*version\s*["']([0-9][A-Za-z0-9.+-]*)["']""")
            )
        )

        return Result(
            gradleVersion,
            agp,
            kotlin,
            capture(scripts, Regex("""\bcompileSdk(?:Version)?\s*(?:=\s*)?["']?(\d+)""")),
            capture(scripts, Regex("""\bminSdk(?:Version)?\s*(?:=\s*)?["']?(\d+)""")),
            capture(scripts, Regex("""\btargetSdk(?:Version)?\s*(?:=\s*)?["']?(\d+)"""))
        )
    }

    /**
     * Removes line and block comments while retaining quoted plugin declarations.
     * Triple-quoted literal bodies are blanked so examples inside them are not parsed.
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

    private fun firstCapture(source: String, patterns: List<Regex>): String? =
        patterns.firstNotNullOfOrNull { capture(source, it) }

    private fun capture(source: String, pattern: Regex): String? =
        pattern.find(source)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
}
