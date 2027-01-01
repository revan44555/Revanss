package com.revanss.app.analysis

import java.security.MessageDigest
import java.util.Locale

object ScanToTranslationMemoryMapper {
    data class Result(
        val segments: List<TranslationMemoryEngine.Segment>,
        val resourceSegments: Int,
        val hardcodedSegments: Int
    )

    fun map(
        manifest: ScanManifest,
        sourceLocale: String,
        targetLocale: String,
        includeHardcoded: Boolean = true
    ): Result {
        val sourceTag = canonicalLocale(sourceLocale)
        val targetTag = canonicalLocale(targetLocale)
        require(sourceTag != "und" && targetTag != "und" && sourceTag != targetTag) {
            "A valid, different source and target locale is required."
        }

        val qaAnalyzer = ResourceQaAnalyzer()
        val resources = selectSourceResources(manifest.resources, sourceTag).mapNotNull { item ->
            if (!item.translatable || item.value.isBlank()) return@mapNotNull null
            val placeholders = if (item.formatted == false) "" else {
                qaAnalyzer.placeholderSignature(item.value)
            }
            val segmentKey = if (item.configuration.isEmpty()) {
                when (item.kind) {
                    "PLURAL" -> item.id + ":" + item.quantity.orEmpty()
                    // Array items share one resource ID; the index in the name keeps them distinct.
                    "STRING_ARRAY" -> item.id + ":" + item.name
                    else -> item.id
                }
            } else {
                listOf(
                    item.id,
                    item.configuration,
                    item.kind,
                    if (item.kind == "PLURAL") item.quantity.orEmpty() else ""
                ).joinToString(":")
            }
            val contextParts = mutableListOf(item.kind, item.name)
            if (item.configuration.isNotEmpty()) contextParts += item.configuration
            contextParts += item.quantity.orEmpty()
            TranslationMemoryEngine.Segment(
                id = stableId("resource", sourceTag, targetTag, segmentKey),
                sourceLocale = sourceTag,
                targetLocale = targetTag,
                sourceText = item.value,
                targetText = "",
                resourceId = item.id,
                contextKey = contextParts.joinToString(":"),
                resourceKind = item.kind,
                placeholderSignature = placeholders,
                markupSignature = item.markupTags.joinToString("/"),
                status = TranslationMemoryEngine.Status.DRAFT,
                provenance = "PROJECT_SCAN:" + item.path,
                updatedAtEpochMillis = 0L
            )
        }

        val hardcoded = if (includeHardcoded) {
            manifest.sourceStrings.asSequence()
                .filter {
                    it.classification == HardcodedStringScanner.Classification.TRANSLATABLE.name ||
                        it.classification == HardcodedStringScanner.Classification.DUPLICATE.name
                }
                .filter { it.value.isNotBlank() }
                .map { item ->
                    TranslationMemoryEngine.Segment(
                        id = stableId("source", sourceTag, targetTag, item.id),
                        sourceLocale = sourceTag,
                        targetLocale = targetTag,
                        sourceText = item.value,
                        targetText = "",
                        resourceId = item.id,
                        contextKey = item.path + ":" + item.line + ":" + item.attribute,
                        resourceKind = "STRING",
                        placeholderSignature = item.protectedTokens.joinToString("|"),
                        status = TranslationMemoryEngine.Status.DRAFT,
                        provenance = "HARDCODED_SCAN:" + item.path + ":" + item.line,
                        updatedAtEpochMillis = 0L
                    )
                }.toList()
        } else {
            emptyList()
        }

        return Result(
            segments = (resources + hardcoded).distinctBy { it.id },
            resourceSegments = resources.size,
            hardcodedSegments = hardcoded.size
        )
    }

    private fun selectSourceResources(
        resources: List<ScanManifest.ResourceItem>,
        sourceLocale: String
    ): List<ScanManifest.ResourceItem> {
        val languageOnly = sourceLocale.substringBefore('-')
        return resources.groupBy { item ->
            listOf(
                item.id,
                if (item.kind == "PLURAL") item.quantity.orEmpty() else "",
                if (item.kind == "STRING_ARRAY") item.name else "",
                item.configuration
            )
        }.values.mapNotNull { variants ->
            variants.mapNotNull { item ->
                val locale = item.locale?.let(::canonicalLocale)
                val priority = when {
                    locale == sourceLocale -> 3
                    locale == languageOnly -> 2
                    item.locale == null -> 1
                    else -> 0
                }
                if (priority == 0) null else item to priority
            }.maxWithOrNull(
                compareBy<Pair<ScanManifest.ResourceItem, Int>>({ it.second }, { it.first.path })
            )?.first
        }.sortedWith(compareBy<ScanManifest.ResourceItem>({ it.id }, { it.name }, { it.configuration }, { it.path }))
    }

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    private fun stableId(kind: String, source: String, target: String, key: String): String {
        val separator = '\u0000'
        val input = kind + separator + source + separator + target + separator + key
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
        return "scan-$hash"
    }

}
