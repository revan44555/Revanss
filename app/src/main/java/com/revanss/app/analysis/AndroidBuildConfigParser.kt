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
        val scripts = ordered.filterKeys {
            it.endsWith(".gradle") || it.endsWith(".gradle.kts")
        }.values.joinToString("\n")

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
                Regex("""com\\.android\\.tools\\.build:gradle:([0-9][A-Za-z0-9.+-]*)"""),
                Regex("""id\\s*\\(\\s*["']com\\.android\\.(?:application|library)["']\\s*\\)\\s*version\\s*["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""id\\s+["']com\\.android\\.(?:application|library)["']\\s+version\\s+["']([0-9][A-Za-z0-9.+-]*)["']""")
            )
        )
        val kotlin = kotlinFromCatalog ?: firstCapture(
            scripts,
            listOf(
                Regex("""id\\s*\\(\\s*["']org\\.jetbrains\\.kotlin\\.(?:android|jvm)["']\\s*\\)\\s*version\\s*["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""id\\s+["']org\\.jetbrains\\.kotlin\\.(?:android|jvm)["']\\s+version\\s+["']([0-9][A-Za-z0-9.+-]*)["']"""),
                Regex("""kotlin\\s*\\(\\s*["'](?:android|jvm)["']\\s*\\)\\s*version\\s*["']([0-9][A-Za-z0-9.+-]*)["']""")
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

    private fun firstCapture(source: String, patterns: List<Regex>): String? =
        patterns.firstNotNullOfOrNull { capture(source, it) }

    private fun capture(source: String, pattern: Regex): String? =
        pattern.find(source)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
}
