package com.revanss.app.analysis

import java.io.StringWriter
import java.text.Normalizer
import java.util.Locale

/**
 * Deterministic, non-destructive resource patch planner for the Turkish resource
 * integration phase. Combines a scan manifest with approved translation memory
 * segments and produces a reviewable values-tr patch plan plus QA findings.
 * It never writes project files; ERROR findings gate delivery.
 */
class ResourcePatchPlanner {
    enum class Severity { ERROR, WARNING }
    enum class EntryStatus { READY, SKIPPED }

    data class PatchEntry(
        val resourceId: String,
        val name: String,
        val kind: String,
        val quantity: String?,
        val sourceValue: String,
        val targetValue: String,
        val status: EntryStatus,
        val reason: String? = null,
        val formatted: Boolean? = null
    )

    data class Finding(
        val code: String,
        val severity: Severity,
        val resourceId: String,
        val message: String
    )

    data class PatchPlan(
        val targetLocale: String,
        val xmlContent: String,
        val localeConfigXml: String,
        val readyEntries: List<PatchEntry>,
        val skippedEntries: List<PatchEntry>,
        val findings: List<Finding>,
        val canDeliver: Boolean
    )

    private data class ResourceGroup(
        val name: String,
        val kind: String,
        val items: List<ScanManifest.ResourceItem>
    )

    private data class ResolvedTranslation(val source: ScanManifest.ResourceItem, val target: String)

    private val qaAnalyzer = ResourceQaAnalyzer()

    fun plan(
        manifest: ScanManifest,
        segments: List<TranslationMemoryEngine.Segment>,
        targetLocale: String = "tr"
    ): PatchPlan {
        val targetTag = canonicalLocale(targetLocale)
        require(targetTag != "und") { "A valid target locale is required." }
        val approved = segments.filter {
            it.status == TranslationMemoryEngine.Status.APPROVED &&
                canonicalLocale(it.targetLocale) == targetTag &&
                it.targetText.isNotBlank()
        }
        val findings = mutableListOf<Finding>()
        val ready = mutableListOf<PatchEntry>()
        val skipped = mutableListOf<PatchEntry>()
        val xmlEntries = mutableListOf<ResolvedTranslation>()

        val sourceResources = manifest.resources.filter { it.translatable && it.value.isNotBlank() }
        val (references, translatable) = sourceResources.partition { isReference(it.value) }
        references.forEach { item ->
            skipped += PatchEntry(item.id, item.name, item.kind, item.quantity, item.value, "",
                EntryStatus.SKIPPED, "Resource reference; not translated")
        }
        for (group in groupResources(translatable)) {
            when (group.kind) {
                "STRING_ARRAY" -> planArray(group, approved, findings, ready, skipped, xmlEntries)
                "PLURAL" -> planPlural(group, approved, findings, ready, skipped, xmlEntries, targetTag)
                else -> planSingle(group, approved, findings, ready, skipped, xmlEntries)
            }
        }

        val xmlContent = if (xmlEntries.isEmpty()) {
            "<resources/>"
        } else {
            renderValuesXml(xmlEntries)
        }
        if (manifest.sourceStrings.isNotEmpty()) {
            // DEX literals cannot be written to values-<locale>; this is informational and does not block delivery.
            findings += Finding("CODE_STRINGS_NOT_PATCHABLE", Severity.WARNING, "",
                "${manifest.sourceStrings.size} kod içi metin yamaya dahil edilmedi; bunlar kod değişikliği gerektirir.")
        }
        val localeConfigXml = LocaleConfigGenerator.generate(
            manifest.resources.mapNotNull { it.locale } + targetTag
        )
        val errors = findings.count { it.severity == Severity.ERROR }
        return PatchPlan(
            targetLocale = targetTag,
            xmlContent = xmlContent,
            localeConfigXml = localeConfigXml,
            readyEntries = ready.sortedWith(compareBy({ it.name }, { it.quantity.orEmpty() })),
            skippedEntries = skipped.sortedWith(compareBy({ it.name }, { it.quantity.orEmpty() })),
            findings = findings.distinctBy { listOf(it.code, it.resourceId, it.message) }
                .sortedWith(compareBy<Finding>({ it.severity.ordinal }, { it.code }, { it.resourceId })),
            canDeliver = errors == 0 && ready.isNotEmpty()
        )
    }

    private fun planSingle(
        group: ResourceGroup,
        approved: List<TranslationMemoryEngine.Segment>,
        findings: MutableList<Finding>,
        ready: MutableList<PatchEntry>,
        skipped: MutableList<PatchEntry>,
        xmlEntries: MutableList<ResolvedTranslation>
    ) {
        if (group.items.size > 1) {
            findings += Finding("DUPLICATE_RESOURCE_KEY", Severity.WARNING, group.items.first().id,
                "Resource '${group.name}' is declared more than once; it was skipped.")
            group.items.forEach { skipped += PatchEntry(it.id, it.name, it.kind, null, it.value, "",
                EntryStatus.SKIPPED, "Duplicate resource key") }
            return
        }
        val item = group.items.first()
        resolve(item, approved, findings)?.let { resolved ->
            if (validate(resolved, findings)) {
                ready += entry(resolved, EntryStatus.READY)
                xmlEntries += resolved
            } else {
                skipped += entry(resolved, EntryStatus.SKIPPED, "QA validation failed")
            }
        } ?: run {
            skipped += PatchEntry(item.id, item.name, item.kind, null, item.value, "", EntryStatus.SKIPPED,
                "No approved translation")
            findings += Finding("MISSING_TRANSLATION", Severity.WARNING, item.id,
                "No approved translation for '${item.name}'.")
        }
    }

    private fun planArray(
        group: ResourceGroup,
        approved: List<TranslationMemoryEngine.Segment>,
        findings: MutableList<Finding>,
        ready: MutableList<PatchEntry>,
        skipped: MutableList<PatchEntry>,
        xmlEntries: MutableList<ResolvedTranslation>
    ) {
        // Arrays are positional: only complete arrays are emitted, never partial ones.
        val resolved = mutableListOf<ResolvedTranslation>()
        for (item in group.items.sortedBy { arrayIndex(it.name) }) {
            val match = resolve(item, approved, findings)
            if (match == null || !validate(match, findings)) {
                findings += Finding("INCOMPLETE_ARRAY", Severity.WARNING, group.items.first().id,
                    "Array '${group.name}' is incomplete; no values-tr array will be generated for it.")
                group.items.forEach { skippedItem ->
                    skipped += PatchEntry(skippedItem.id, skippedItem.name, skippedItem.kind, null,
                        skippedItem.value, "", EntryStatus.SKIPPED, "Incomplete array")
                }
                return
            }
            resolved += match
        }
        resolved.forEach { ready += entry(it, EntryStatus.READY) }
        xmlEntries += resolved
    }

    private fun planPlural(
        group: ResourceGroup,
        approved: List<TranslationMemoryEngine.Segment>,
        findings: MutableList<Finding>,
        ready: MutableList<PatchEntry>,
        skipped: MutableList<PatchEntry>,
        xmlEntries: MutableList<ResolvedTranslation>,
        targetTag: String
    ) {
        // Turkish has a single CLDR plural form ("other"); other quantities are never selected at runtime.
        val turkish = targetTag.substringBefore('-') == "tr"
        val resolved = mutableListOf<ResolvedTranslation>()
        for (item in group.items.sortedBy { pluralOrder(it.quantity) }) {
            if (turkish && item.quantity != "other") {
                skipped += PatchEntry(item.id, item.name, item.kind, item.quantity, item.value, "",
                    EntryStatus.SKIPPED, "Türkçede yalnızca 'other' biçimi kullanılır")
                continue
            }
            val match = resolve(item, approved, findings)
            if (match == null) {
                skipped += PatchEntry(item.id, item.name, item.kind, item.quantity, item.value, "",
                    EntryStatus.SKIPPED, "No approved translation for quantity '${item.quantity}'")
                findings += Finding("MISSING_PLURAL_QUANTITY", Severity.WARNING, item.id,
                    "No approved translation for plural '${item.name}' quantity '${item.quantity}'.")
                continue
            }
            if (!validate(match, findings)) {
                skipped += entry(match, EntryStatus.SKIPPED, "QA validation failed")
                continue
            }
            resolved += match
            ready += entry(match, EntryStatus.READY)
        }
        if (resolved.isNotEmpty()) {
            xmlEntries += resolved
            if (resolved.none { it.source.quantity == "other" }) {
                findings += Finding("PLURAL_MISSING_OTHER", Severity.WARNING, group.items.first().id,
                    "Plural '${group.name}' has no 'other' quantity form in the patch.")
            }
        }
    }

    /** Exact source-text match against approved segments; ambiguous targets are rejected. */
    private fun resolve(
        item: ScanManifest.ResourceItem,
        approved: List<TranslationMemoryEngine.Segment>,
        findings: MutableList<Finding>
    ): ResolvedTranslation? {
        val wanted = canonicalText(item.value)
        val matches = approved.filter { segment ->
            canonicalText(segment.sourceText) == wanted && kindCompatible(item.kind, segment.resourceKind) &&
                (item.kind != "PLURAL" || pluralQuantity(segment.contextKey) == item.quantity)
        }
        val targets = matches.map { it.targetText }.distinct()
        if (targets.size > 1) {
            findings += Finding("AMBIGUOUS_TRANSLATION", Severity.ERROR, item.id,
                "Multiple approved translations exist for '${item.name}'; resolve the conflict first.")
            return null
        }
        if (targets.isEmpty()) return null
        return ResolvedTranslation(item, targets.single())
    }

    private fun kindCompatible(sourceKind: String, segmentKind: String): Boolean = when (sourceKind) {
        "PLURAL" -> segmentKind.equals("PLURAL", ignoreCase = true)
        "STRING_ARRAY" -> segmentKind.isBlank() ||
            segmentKind.equals("STRING_ARRAY", ignoreCase = true) ||
            segmentKind.equals("STRING", ignoreCase = true)
        else -> segmentKind.isBlank() || segmentKind.equals("STRING", ignoreCase = true)
    }

    private fun validate(resolved: ResolvedTranslation, findings: MutableList<Finding>): Boolean {
        val item = resolved.source
        val before = findings.size
        if (item.formatted != false &&
            qaAnalyzer.placeholderSignature(item.value) != qaAnalyzer.placeholderSignature(resolved.target)
        ) {
            findings += Finding("PLACEHOLDER_MISMATCH", Severity.ERROR, item.id,
                "Formatting placeholders differ between source and translation for '${item.name}'.")
        }
        if (TranslationMemoryEngine.markupSignature(item.value) !=
            TranslationMemoryEngine.markupSignature(resolved.target)
        ) {
            findings += Finding("MARKUP_MISMATCH", Severity.ERROR, item.id,
                "Inline markup tags differ between source and translation for '${item.name}'.")
        }
        return findings.size == before
    }

    private fun entry(resolved: ResolvedTranslation, status: EntryStatus, reason: String? = null) =
        PatchEntry(
            resourceId = resolved.source.id,
            name = resolved.source.name,
            kind = resolved.source.kind,
            quantity = resolved.source.quantity,
            sourceValue = resolved.source.value,
            targetValue = resolved.target,
            status = status,
            reason = reason,
            formatted = resolved.source.formatted
        )

    private fun groupResources(resources: List<ScanManifest.ResourceItem>): List<ResourceGroup> {
        val groups = linkedMapOf<String, MutableList<ScanManifest.ResourceItem>>()
        resources.forEach { item ->
            val key = when (item.kind) {
                "STRING_ARRAY" -> "array:" + item.name.substringBeforeLast('[', item.name)
                "PLURAL" -> "plural:" + item.name
                else -> "string:" + item.name + "#" + item.id
            }
            groups.getOrPut(key) { mutableListOf() } += item
        }
        return groups.map { (key, items) ->
            val kind = items.first().kind
            ResourceGroup(
                name = when (kind) {
                    "STRING_ARRAY" -> key.removePrefix("array:")
                    "PLURAL" -> key.removePrefix("plural:")
                    else -> items.first().name
                },
                kind = kind,
                items = items
            )
        }.sortedBy { it.name }
    }

    private fun renderValuesXml(entries: List<ResolvedTranslation>): String {
        val writer = StringWriter()
        val xml = SafeXmlSerializer().apply {
            setOutput(writer)
            startDocument("UTF-8", true)
            startTag("", "resources")
            val singles = entries.filter { it.source.kind != "STRING_ARRAY" && it.source.kind != "PLURAL" }
            val arrays = entries.filter { it.source.kind == "STRING_ARRAY" }
                .groupBy { it.source.name.substringBeforeLast('[', it.source.name) }
            val plurals = entries.filter { it.source.kind == "PLURAL" }
                .groupBy { it.source.name }
            singles.sortedBy { it.source.name }.forEach { resolved ->
                val item = resolved.source
                startTag("", "string").attribute("", "name", item.name)
                if (item.formatted == false) attribute("", "formatted", "false")
                text(resolved.target)
                endTag("", "string")
            }
            arrays.toSortedMap().forEach { (name, items) ->
                startTag("", "string-array").attribute("", "name", name)
                items.sortedBy { arrayIndex(it.source.name) }.forEach { resolved ->
                    startTag("", "item").text(resolved.target).endTag("", "item")
                }
                endTag("", "string-array")
            }
            plurals.toSortedMap().forEach { (name, items) ->
                startTag("", "plurals").attribute("", "name", name)
                items.sortedBy { pluralOrder(it.source.quantity) }.forEach { resolved ->
                    startTag("", "item").attribute("", "quantity", resolved.source.quantity.orEmpty())
                    text(resolved.target)
                    endTag("", "item")
                }
                endTag("", "plurals")
            }
            endTag("", "resources")
            endDocument()
            flush()
        }
        return writer.toString()
    }

    /** Values starting with @ or ? are resource/theme references, not translatable text. */
    private fun isReference(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.startsWith("@") || trimmed.startsWith("?")
    }

    private fun arrayIndex(name: String): Int =
        Regex("\\[(\\d+)\\]$").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private fun pluralOrder(quantity: String?): Int =
        listOf("zero", "one", "two", "few", "many", "other").indexOf(quantity).let { if (it < 0) 99 else it }

    /** Plural quantity is carried as the last context-key segment, as produced by the scan mapper. */
    private fun pluralQuantity(contextKey: String): String? {
        val parts = contextKey.split(':')
        return parts.lastOrNull()?.takeIf { parts.size >= 3 && it.isNotBlank() }
    }

    private fun canonicalText(value: String): String = Normalizer.normalize(
        value.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC
    )

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()
}
