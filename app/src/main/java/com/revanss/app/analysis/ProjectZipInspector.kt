package com.revanss.app.analysis

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/** Read-only ZIP inventory. Entries are never extracted, so paths cannot escape a destination. */
class ProjectZipInspector(private val limits: Limits = Limits()) {
    data class Limits(
        val maxEntries: Int = 20_000,
        val maxEntryBytes: Long = 32L * 1024 * 1024,
        val maxTotalBytes: Long = 256L * 1024 * 1024
    )

    data class Report(
        val entryCount: Int,
        val totalUncompressedBytes: Long,
        val gradleRoots: List<String>,
        val modules: List<String>,
        val manifests: List<String>,
        val resourceDirectories: List<String>,
        val localeQualifiers: List<String>,
        val stringsXmlFiles: List<String>,
        val resourceEntries: List<ValuesResourceParser.Entry>,
        val warnings: List<String>
    )

    fun inspect(input: InputStream): Report {
        val paths = linkedSetOf<String>()
        val resourceXml = linkedMapOf<String, ByteArray>()
        val warnings = mutableListOf<String>()
        var entries = 0
        var totalBytes = 0L

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= limits.maxEntries) { "ZIP entry limit exceeded." }
                val path = entry.name
                require(isSafePath(path)) { "Unsafe ZIP entry path: $path" }
                if (!entry.isDirectory) paths += path.trimEnd('/')

                var entryBytes = 0L
                val captureValuesXml = !entry.isDirectory &&
                    path.endsWith(".xml", ignoreCase = true) &&
                    Regex("(^|/)res/values[^/]*/").containsMatchIn(path)
                val captured = if (captureValuesXml) ByteArrayOutputStream() else null
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    entryBytes += read
                    totalBytes += read
                    require(entryBytes <= limits.maxEntryBytes) { "ZIP entry exceeds uncompressed size limit: $path" }
                    require(totalBytes <= limits.maxTotalBytes) { "ZIP exceeds total uncompressed size limit." }
                    captured?.write(buffer, 0, read)
                }
                if (captured != null) resourceXml[path] = captured.toByteArray()
                zip.closeEntry()
            }
        }

        val gradleRoots = paths.filter {
            it.substringAfterLast('/') in setOf("settings.gradle", "settings.gradle.kts")
        }.map { it.substringBeforeLast('/', "") }.distinct().sorted()
        val manifests = paths.filter { it.substringAfterLast('/') == "AndroidManifest.xml" }.sorted()
        val resourceDirs = paths.mapNotNull { path ->
            val parts = path.split('/')
            val resIndex = parts.indexOf("res")
            if (resIndex >= 0 && resIndex + 1 < parts.size && parts[resIndex + 1].startsWith("values")) {
                parts.take(resIndex + 2).joinToString("/")
            } else null
        }.distinct().sorted()
        val locales = resourceDirs.mapNotNull { directory ->
            val name = directory.substringAfterLast('/')
            if (!name.startsWith("values-")) null else name.removePrefix("values-").takeIf(::looksLikeLocale)
        }.distinct().sorted()
        val stringsFiles = paths.filter {
            it.substringAfterLast('/') in setOf("strings.xml", "plurals.xml") && "/res/values" in "/$it"
        }.sorted()
        val resourceEntries = mutableListOf<ValuesResourceParser.Entry>()
        resourceXml.forEach { (path, bytes) ->
            runCatching { ValuesResourceParser().parse(ByteArrayInputStream(bytes)) }
                .onSuccess { resourceEntries += it }
                .onFailure { warnings += "Could not parse values XML $path: ${it.message ?: "invalid XML"}" }
        }
        val modules = gradleRoots.map { root -> if (root.isBlank()) ":" else ":" + root.replace('/', ':') }

        if (gradleRoots.isEmpty()) warnings += "No Gradle settings file found; archive may not be a project root."
        if (manifests.isEmpty()) warnings += "No AndroidManifest.xml found."
        if (entries == 0) warnings += "Archive contains no entries."

        return Report(entries, totalBytes, gradleRoots, modules.distinct(), manifests,
            resourceDirs, locales, stringsFiles, resourceEntries, warnings)
    }

    private fun isSafePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith('/') || path.startsWith('\\')) return false
        if (path.contains('\\') || path.contains('\u0000') || Regex("^[A-Za-z]:").containsMatchIn(path)) return false
        return path.split('/').none { it == ".." || it == "." }
    }

    private fun looksLikeLocale(value: String): Boolean {
        val normalized = value.replace('_', '-')
        return Regex("^(b\\+[A-Za-z0-9+-]+|[a-zA-Z]{2,3}(-r[A-Z]{2}|-[A-Za-z]{4}|-[A-Za-z]{2})?)$")
            .matches(normalized) && normalized.lowercase(Locale.ROOT) != "night"
    }
}
