package com.revanss.app.analysis

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Read-only ZIP inventory. Entries are never extracted, so paths cannot escape a destination. */
class ProjectZipInspector(
    private val limits: Limits = Limits(),
    private val settingsParser: GradleSettingsParser = GradleSettingsParser(),
    private val buildConfigParser: AndroidBuildConfigParser = AndroidBuildConfigParser()
) {
    data class Limits(
        val maxEntries: Int = 20_000,
        val maxEntryBytes: Long = 32L * 1024 * 1024,
        val maxTotalBytes: Long = 256L * 1024 * 1024,
        val maxSourceScanBytes: Long = 16L * 1024 * 1024,
        val maxSourceFiles: Int = 2_000
    )

    data class Report(
        val entryCount: Int,
        val totalUncompressedBytes: Long,
        val gradleRoots: List<String>,
        val modules: List<String>,
        val moduleProjectDirectories: Map<String, String>,
        val buildConfig: AndroidBuildConfigParser.Result,
        val manifests: List<String>,
        val resourceDirectories: List<String>,
        val localeQualifiers: List<String>,
        val stringsXmlFiles: List<String>,
        val resourceEntries: List<ValuesResourceParser.Entry>,
        val resourceQaFindings: List<ResourceQaAnalyzer.Finding>,
        val hardcodedStringCandidates: List<HardcodedStringScanner.Candidate>,
        val scanManifest: ScanManifest,
        val warnings: List<String>
    )

    fun inspect(input: InputStream): Report {
        val paths = linkedSetOf<String>()
        val seenFilePaths = mutableSetOf<String>()
        val resourceXml = linkedMapOf<String, ByteArray>()
        val settingsScripts = linkedMapOf<String, ByteArray>()
        val buildFiles = linkedMapOf<String, ByteArray>()
        val sourceFiles = linkedMapOf<String, ByteArray>()
        val warnings = mutableListOf<String>()
        var capturedSourceBytes = 0L
        var sourceScanLimited = false
        var entries = 0
        var totalBytes = 0L

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= limits.maxEntries) { "ZIP entry limit exceeded." }
                val path = entry.name
                require(isSafePath(path)) { "Unsafe ZIP entry path: $path" }
                val normalizedPath = path.trimEnd('/')
                val duplicatePath = !entry.isDirectory && !seenFilePaths.add(normalizedPath)
                if (duplicatePath) {
                    warnings += "Duplicate ZIP entry ignored: $normalizedPath"
                } else if (!entry.isDirectory) {
                    paths += normalizedPath
                }

                val fileName = path.substringAfterLast('/')
                val captureValuesXml = !duplicatePath && !entry.isDirectory &&
                    path.endsWith(".xml", ignoreCase = true) &&
                    Regex("(^|/)res/values[^/]*/").containsMatchIn(path)
                val captureSettings = !duplicatePath && !entry.isDirectory &&
                    fileName in setOf("settings.gradle", "settings.gradle.kts")
                val captureBuildConfig = !duplicatePath && !entry.isDirectory && (
                    fileName == "build.gradle" || fileName == "build.gradle.kts" ||
                        fileName == "gradle-wrapper.properties" ||
                        fileName == "libs.versions.toml"
                    )
                val isSourceForScan = !duplicatePath && !entry.isDirectory && isUiSourcePath(path)
                val canCaptureSource = isSourceForScan &&
                    sourceFiles.size < limits.maxSourceFiles &&
                    capturedSourceBytes < limits.maxSourceScanBytes
                if (isSourceForScan && !canCaptureSource) sourceScanLimited = true
                val captured = if (captureValuesXml || captureSettings || captureBuildConfig || canCaptureSource) {
                    ByteArrayOutputStream()
                } else null

                var entryBytes = 0L
                var sourceEntryCapturedBytes = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    entryBytes += read
                    totalBytes += read
                    require(entryBytes <= limits.maxEntryBytes) { "ZIP entry exceeds uncompressed size limit: $path" }
                    require(totalBytes <= limits.maxTotalBytes) { "ZIP exceeds total uncompressed size limit." }
                    if (captured != null) {
                        val isSourceCapture = canCaptureSource && !captureValuesXml &&
                            !captureSettings && !captureBuildConfig
                        if (isSourceCapture) {
                            val remaining = (
                                limits.maxSourceScanBytes - capturedSourceBytes - sourceEntryCapturedBytes
                            ).coerceAtLeast(0)
                            val allowed = minOf(read.toLong(), remaining).toInt()
                            if (allowed > 0) {
                                captured.write(buffer, 0, allowed)
                                sourceEntryCapturedBytes += allowed
                            }
                            if (allowed < read) sourceScanLimited = true
                        } else {
                            captured.write(buffer, 0, read)
                        }
                    }
                }
                if (captured != null) {
                    when {
                        captureSettings -> settingsScripts[path] = captured.toByteArray()
                        captureBuildConfig -> buildFiles[path] = captured.toByteArray()
                        captureValuesXml -> resourceXml[path] = captured.toByteArray()
                        else -> {
                            val bytes = captured.toByteArray()
                            sourceFiles[path] = bytes
                            capturedSourceBytes += bytes.size
                        }
                    }
                }
                zip.closeEntry()
            }
        }

        val gradleRoots = settingsScripts.keys.map { it.substringBeforeLast('/', "") }.distinct().sorted()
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
            if (!name.startsWith("values-")) null else extractLocaleQualifier(name.removePrefix("values-"))
        }.distinct().sorted()
        val stringsFiles = paths.filter {
            it.substringAfterLast('/') in setOf("strings.xml", "plurals.xml") && "/res/values" in "/$it"
        }.sorted()

        val resourceEntries = mutableListOf<ValuesResourceParser.Entry>()
        val manifestResources = mutableListOf<ScanManifest.ResourceItem>()
        resourceXml.forEach { (path, bytes) ->
            runCatching { ValuesResourceParser().parse(ByteArrayInputStream(bytes)) }
                .onSuccess { entriesForFile ->
                    resourceEntries += entriesForFile
                    val segments = path.split('/')
                    val resIndex = segments.indexOf("res")
                    val valuesFolder = segments.getOrNull(resIndex + 1).orEmpty()
                    val locale = if (valuesFolder.startsWith("values-")) {
                        extractLocaleQualifier(valuesFolder.removePrefix("values-"))
                    } else null
                    val logicalRoot = if (resIndex >= 0) {
                        segments.take(resIndex) + listOf("res", "values")
                    } else {
                        segments.dropLast(1)
                    }
                    entriesForFile.forEach { entry ->
                        val logicalKey = (logicalRoot + listOf(
                            entry.kind.name, entry.name, entry.quantity.orEmpty()
                        )).joinToString("/")
                        manifestResources += ScanManifest.ResourceItem(
                            id = ScanManifest.resourceId(logicalKey),
                            path = path,
                            locale = locale,
                            name = entry.name,
                            kind = entry.kind.name,
                            value = entry.value,
                            translatable = entry.translatable,
                            formatted = entry.formatted,
                            quantity = entry.quantity,
                            hasMarkup = entry.hasMarkup,
                            markupTags = entry.markupTags
                        )
                    }
                }
                .onFailure { warnings += "Could not parse values XML $path: ${it.message ?: "invalid XML"}" }
        }

        val scannedCandidates = sourceFiles.flatMap { (path, bytes) ->
            runCatching { HardcodedStringScanner().scan(path, bytes.toString(Charsets.UTF_8)) }
                .getOrElse {
                    warnings += "Could not scan source file $path: ${it.message ?: "invalid source"}"
                    emptyList()
                }
        }.take(5_000)
        val duplicateValues = scannedCandidates.groupingBy { it.value }.eachCount()
            .filterValues { it > 1 }.keys
        val hardcodedCandidates = scannedCandidates.map { candidate ->
            if (candidate.value in duplicateValues) {
                candidate.copy(classification = HardcodedStringScanner.Classification.DUPLICATE)
            } else {
                candidate
            }
        }

        if (sourceScanLimited) {
            warnings += "Hardcoded-string scan was limited by source file/byte budget."
        }

        val modules = linkedSetOf<String>()
        val moduleDirectories = sortedMapOf<String, String>()
        settingsScripts.forEach { (settingsPath, bytes) ->
            val root = settingsPath.substringBeforeLast('/', "")
            val parsed = runCatching { settingsParser.parse(bytes.toString(Charsets.UTF_8)) }
                .onFailure { warnings += "Could not parse Gradle settings $settingsPath: ${it.message}" }
                .getOrNull() ?: return@forEach
            parsed.modules.forEach { module ->
                modules += module
                val relative = parsed.projectDirectories[module]
                    ?: module.removePrefix(":").replace(':', '/')
                moduleDirectories[module] = listOf(root, relative).filter { it.isNotBlank() }.joinToString("/")
                    .ifBlank { "." }
            }
        }

        val buildConfig = buildConfigParser.parse(
            buildFiles.mapValues { (_, bytes) -> bytes.toString(Charsets.UTF_8) }
        )
        if (buildFiles.isEmpty()) warnings += "No Gradle build configuration files found."
        if (gradleRoots.isEmpty()) warnings += "No Gradle settings file found; archive may not be a project root."
        if (manifests.isEmpty()) warnings += "No AndroidManifest.xml found."
        if (entries == 0) warnings += "Archive contains no entries."

        val manifestSourceStrings = hardcodedCandidates.map { candidate ->
            ScanManifest.SourceStringItem(
                id = ScanManifest.sourceStringId(
                    candidate.path, candidate.line, candidate.attribute, candidate.value
                ),
                path = candidate.path,
                line = candidate.line,
                attribute = candidate.attribute,
                value = candidate.value,
                confidence = candidate.confidence.name,
                classification = candidate.classification.name,
                reason = candidate.reason,
                protectedTokens = candidate.protectedTokens
            )
        }
        val scanManifest = ScanManifest(
            resources = manifestResources,
            sourceStrings = manifestSourceStrings
        )
        val resourceQaFindings = ResourceQaAnalyzer().analyze(manifestResources)

        return Report(
            entries, totalBytes, gradleRoots, modules.toList().sorted(), moduleDirectories,
            buildConfig, manifests, resourceDirs, locales, stringsFiles, resourceEntries,
            resourceQaFindings, hardcodedCandidates, scanManifest, warnings
        )
    }

    private fun isUiSourcePath(path: String): Boolean {
        val normalized = path
        val isSourceTree = Regex("(^|/)src/").containsMatchIn(normalized)
        val extension = normalized.substringAfterLast('.', "").lowercase()
        if (!isSourceTree) return false
        if (extension == "kt" || extension == "java") return true
        return extension == "xml" && Regex("(^|/)res/layout[^/]*/").containsMatchIn(normalized)
    }

    private fun isSafePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith('/') || path.startsWith('\\')) return false
        if (path.contains('\\') || path.contains('\u0000') || Regex("^[A-Za-z]:").containsMatchIn(path)) return false
        return path.split('/').none { it == ".." || it == "." }
    }

    private fun extractLocaleQualifier(value: String): String? {
        val normalized = value.replace('_', '-')
        if (normalized.startsWith("b+", ignoreCase = true)) {
            val languageTag = normalized.substringBefore('-')
            return languageTag.takeIf {
                Regex("(?i)^b\\+[a-z]{2,3}(?:\\+[a-z]{4})?(?:\\+[a-z]{2}|\\+[0-9]{3})?$")
                    .matches(it)
            }
        }

        val parts = normalized.split('-')
        val language = parts.firstOrNull()?.takeIf { it.matches(Regex("(?i)^[a-z]{2,3}$")) }
            ?: return null
        val region = when {
            parts.size >= 2 && parts[1].matches(Regex("(?i)^r[A-Z]{2}$")) -> "-${parts[1]}"
            parts.size >= 2 && parts[1].matches(Regex("(?i)^[A-Z]{4}$")) -> "-${parts[1]}"
            parts.size >= 2 && parts[1].matches(Regex("(?i)^[A-Z]{2}$")) -> "-${parts[1]}"
            else -> ""
        }
        return language + region
    }
}
