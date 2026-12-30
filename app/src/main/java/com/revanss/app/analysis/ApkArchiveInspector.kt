package com.revanss.app.analysis

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.zip.ZipInputStream

/** Bounded, read-only inventory of a single APK. Does not extract entries or execute embedded code; it decodes selected metadata and DEX string tables. */
class ApkArchiveInspector(private val limits: Limits = Limits()) {
    enum class InspectionStep { ARCHIVE, METADATA, RESOURCES, COMPLETE }

    data class Limits(
        val maxEntries: Int = 40_000,
        val maxEntryUncompressedBytes: Long = 64L * 1024 * 1024,
        val maxTotalUncompressedBytes: Long = 1024L * 1024 * 1024,
        val maxCompressionRatio: Long = 1_000L
    ) {
        init {
            require(maxEntries > 0)
            require(maxEntryUncompressedBytes > 0)
            require(maxTotalUncompressedBytes > 0)
            require(maxCompressionRatio > 0)
        }
    }

    data class Entry(
        val path: String,
        val uncompressedBytes: Long,
        val compressedBytes: Long?,
        val isDirectory: Boolean
    )

    data class DexFileReport(val path: String, val report: DexStringTableInspector.Report)

    data class Report(
        val sha256: String,
        val entryCount: Int,
        val totalUncompressedBytes: Long,
        val entries: List<Entry>,
        val dexFiles: List<String>,
        val dexStringReports: List<DexFileReport>,
        val nativeAbis: List<String>,
        val assetFiles: List<String>,
        val hasManifest: Boolean,
        val hasResourceTable: Boolean,
        val hasClassesDex: Boolean,
        val warnings: List<String>,
        val manifestMetadata: BinaryAndroidManifestParser.Metadata?,
        val resourceTableReport: ArscResourceTableInspector.Report?
    ) {
        val isLikelyApk: Boolean
            get() = hasManifest && (hasResourceTable || hasClassesDex)
    }

    class InspectionException(message: String) : IllegalArgumentException(message)

    fun inspect(input: InputStream, cancellationCheck: () -> Unit = {}): Report =
        inspectWithProgress(input, cancellationCheck, {})

    fun inspectWithProgress(
        input: InputStream,
        cancellationCheck: () -> Unit = {},
        progressCheck: (InspectionStep) -> Unit = {}
    ): Report {
        progressCheck(InspectionStep.ARCHIVE)
        val digest = MessageDigest.getInstance("SHA-256")
        val digestInput = DigestInputStream(BufferedInputStream(input), digest)
        val entries = mutableListOf<Entry>()
        val seenPaths = HashSet<String>()
        val dexFiles = sortedSetOf<String>()
        val dexStringReports = mutableListOf<DexFileReport>()
        var totalDexScanBytes = 0L
        var totalDexStrings = 0
        var totalDexCharacters = 0
        val nativeAbis = sortedSetOf<String>()
        val assetFiles = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var totalUncompressed = 0L
        var hasManifest = false
        var hasResourceTable = false
        var hasClassesDex = false
        var manifestCapture = ByteArrayOutputStream()
        var manifestCaptureTooLarge = false
        var resourceTableCapture = ByteArrayOutputStream()
        var resourceTableCaptureTooLarge = false

        ZipInputStream(digestInput).use { zip ->
            while (true) {
                cancellationCheck()
                val item = zip.nextEntry ?: break
                val path = validatePath(item.name)
                val pathKey = path.removeSuffix("/")
                if (!seenPaths.add(pathKey)) throw InspectionException("Duplicate APK entry: $path")
                if (entries.size >= limits.maxEntries) {
                    throw InspectionException("APK entry count exceeds ${limits.maxEntries}")
                }

                val isDexEntry = DEX_PATTERN.matches(path)
                var dexCapture: ByteArrayOutputStream? =
                    if (isDexEntry && totalDexScanBytes < MAX_TOTAL_DEX_BYTES) ByteArrayOutputStream() else null
                var dexCaptureTooLarge = isDexEntry && dexCapture == null
                var entryBytes = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    cancellationCheck()
                    val read = zip.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    if (isDexEntry && !dexCaptureTooLarge) {
                        val nextEntryBytes = entryBytes + read
                        if (nextEntryBytes > MAX_DEX_ENTRY_BYTES ||
                            totalDexScanBytes + nextEntryBytes > MAX_TOTAL_DEX_BYTES
                        ) {
                            dexCaptureTooLarge = true
                            dexCapture = null
                        } else {
                            dexCapture?.write(buffer, 0, read)
                        }
                    }
                    if (item.name == "resources.arsc" && !resourceTableCaptureTooLarge) {
                        if (resourceTableCapture.size().toLong() + read > MAX_RESOURCE_TABLE_BYTES) {
                            resourceTableCaptureTooLarge = true
                            resourceTableCapture = ByteArrayOutputStream(0)
                        } else resourceTableCapture.write(buffer, 0, read)
                    }
                    if (item.name == "AndroidManifest.xml" && !manifestCaptureTooLarge) {
                        if (manifestCapture.size().toLong() + read > MAX_MANIFEST_BYTES) {
                            manifestCaptureTooLarge = true
                            manifestCapture = ByteArrayOutputStream(0)
                        } else manifestCapture.write(buffer, 0, read)
                    }
                    entryBytes += read
                    totalUncompressed += read
                    if (entryBytes > limits.maxEntryUncompressedBytes) {
                        throw InspectionException("APK entry exceeds expanded-size limit: $path")
                    }
                    if (totalUncompressed > limits.maxTotalUncompressedBytes) {
                        throw InspectionException("APK exceeds total expanded-size limit")
                    }
                }

                val compressedBytes = item.compressedSize.takeIf { it >= 0L }
                if (compressedBytes != null &&
                    ((compressedBytes == 0L && entryBytes > 0L) ||
                        (compressedBytes > 0L && entryBytes.toDouble() / compressedBytes.toDouble() > limits.maxCompressionRatio.toDouble()))
                ) {
                    throw InspectionException("APK compression ratio exceeds limit: $path")
                }

                val directory = item.isDirectory || path.endsWith("/")
                entries += Entry(path, entryBytes, compressedBytes, directory)
                if (!directory) {
                    when {
                        path == "AndroidManifest.xml" -> hasManifest = true
                        path == "resources.arsc" -> hasResourceTable = true
                        DEX_PATTERN.matches(path) -> {
                            dexFiles += path
                            if (path == "classes.dex") hasClassesDex = true
                        }
                        path.startsWith("lib/") && path.endsWith(".so") ->
                            path.split('/').getOrNull(1)?.let(nativeAbis::add)
                        path.startsWith("assets/") -> assetFiles += path
                    }
                }
                zip.closeEntry()
                if (!directory && isDexEntry) {
                    totalDexScanBytes += entryBytes
                    if (dexCaptureTooLarge || dexCapture == null) {
                        warnings += "DEX entry $path exceeded the DEX scan byte budget; string extraction was skipped."
                    } else {
                        val remainingStrings = MAX_TOTAL_DEX_STRINGS - totalDexStrings
                        val remainingCharacters = MAX_TOTAL_DEX_CHARACTERS - totalDexCharacters
                        if (remainingStrings <= 0 || remainingCharacters <= 0) {
                            warnings += "APK-wide DEX string budget reached; remaining DEX files were not decoded."
                        } else {
                            try {
                                val dexReport = DexStringTableInspector(
                                    maxDexBytes = MAX_DEX_ENTRY_BYTES.toInt(),
                                    maxStrings = remainingStrings,
                                    maxTotalCharacters = remainingCharacters
                                ).inspect(dexCapture.toByteArray(), cancellationCheck)
                                dexStringReports += DexFileReport(path, dexReport)
                                totalDexStrings += dexReport.declaredStringCount
                                totalDexCharacters += dexReport.decodedCharacterCount
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                warnings += "DEX strings could not be decoded from $path: " +
                                    (error.message ?: "invalid DEX")
                            }
                        }
                    }
                }
            }
            // ZipInputStream stops at the central directory. Drain the remaining bytes
            // through the digest stream so SHA-256 covers the complete APK file.
            val drainBuffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                cancellationCheck()
                if (digestInput.read(drainBuffer) < 0) break
            }
        }

        if (entries.isEmpty()) throw InspectionException("Input is not a readable APK archive.")
        if (!hasManifest) warnings += "AndroidManifest.xml is missing; this may not be a complete APK."
        if (manifestCaptureTooLarge) warnings += "AndroidManifest.xml exceeds the metadata parser size limit."
        if (resourceTableCaptureTooLarge) warnings += "resources.arsc exceeds the resource parser size limit."
        progressCheck(InspectionStep.METADATA)
        val manifestMetadata = if (hasManifest && !manifestCaptureTooLarge) {
            runCatching { BinaryAndroidManifestParser().parse(manifestCapture.toByteArray()) }
                .onFailure { warnings += "Manifest metadata could not be decoded: " + (it.message ?: "invalid binary XML") }
                .getOrNull()
        } else null
        progressCheck(InspectionStep.RESOURCES)
        val resourceTableReport = if (hasResourceTable && !resourceTableCaptureTooLarge) {
            try {
                ArscResourceTableInspector().inspect(resourceTableCapture.toByteArray(), cancellationCheck)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                warnings += "Resource table could not be decoded: " + (error.message ?: "invalid resources.arsc")
                null
            }
        } else null
        if (resourceTableReport != null) warnings += resourceTableReport.warnings
        if (!hasResourceTable) warnings += "resources.arsc is missing; resource localization may be unavailable."
        if (!hasClassesDex) warnings += "classes.dex is missing; this may be a split or resource-only APK."
        if (dexFiles.size > 1) warnings += "Multiple DEX files detected."
        if (nativeAbis.isNotEmpty()) warnings += "Native libraries detected; ABI and ELF compatibility need separate checks."

        progressCheck(InspectionStep.COMPLETE)
        return Report(
            sha256 = digest.digest().toHex(),
            entryCount = entries.size,
            totalUncompressedBytes = totalUncompressed,
            entries = entries,
            dexFiles = dexFiles.toList(),
            dexStringReports = dexStringReports,
            nativeAbis = nativeAbis.toList(),
            assetFiles = assetFiles.sorted(),
            hasManifest = hasManifest,
            hasResourceTable = hasResourceTable,
            hasClassesDex = hasClassesDex,
            warnings = warnings,
            manifestMetadata = manifestMetadata,
            resourceTableReport = resourceTableReport
        )
    }

    private fun validatePath(rawPath: String): String {
        if (rawPath.isBlank() || '\u0000' in rawPath || '\\' in rawPath) {
            throw InspectionException("Unsafe APK entry path")
        }
        if (rawPath.startsWith("/") || DRIVE_PREFIX.containsMatchIn(rawPath)) {
            throw InspectionException("Absolute APK entry path is not allowed: $rawPath")
        }
        val normalized = rawPath.removeSuffix("/")
        if (normalized.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            throw InspectionException("Unsafe APK entry path: $rawPath")
        }
        return rawPath
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte ->
        "%02x".format(Locale.ROOT, byte.toInt() and 0xff)
    }

    private companion object {
        val DEX_PATTERN = Regex("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")
        const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
        const val MAX_RESOURCE_TABLE_BYTES = 64 * 1024 * 1024
        const val MAX_DEX_ENTRY_BYTES = 32L * 1024 * 1024
        const val MAX_TOTAL_DEX_BYTES = 64L * 1024 * 1024
        const val MAX_TOTAL_DEX_STRINGS = 500_000
        const val MAX_TOTAL_DEX_CHARACTERS = 4 * 1024 * 1024
        val DRIVE_PREFIX = Regex("^[A-Za-z]:")
    }
}
