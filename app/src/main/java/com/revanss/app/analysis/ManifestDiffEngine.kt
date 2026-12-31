package com.revanss.app.analysis

import java.security.MessageDigest

/**
 * Deterministic diff between two scan manifests. Resource items are matched by
 * their stable logical ID; DEX source-string candidates are matched by their
 * logical key (path + line + attribute) because their IDs embed the value.
 * Unchanged entries are excluded from retransmission sets so approved
 * translations are not sent again.
 */
class ManifestDiffEngine {
    enum class Change { ADDED, REMOVED, MODIFIED, UNCHANGED }

    data class ResourceDelta(
        val id: String,
        val name: String,
        val change: Change,
        val previousFingerprint: String? = null,
        val currentFingerprint: String? = null
    )

    data class SourceStringDelta(
        val logicalKey: String,
        val change: Change,
        val previousFingerprint: String? = null,
        val currentFingerprint: String? = null
    )

    data class Result(
        val resources: List<ResourceDelta>,
        val sourceStrings: List<SourceStringDelta>
    ) {
        val hasChanges: Boolean
            get() = resources.any { it.change != Change.UNCHANGED } ||
                sourceStrings.any { it.change != Change.UNCHANGED }

        /** Resource IDs that still need translation work: added or modified only. */
        val retransmitResourceIds: Set<String>
            get() = resources.filter { it.change == Change.ADDED || it.change == Change.MODIFIED }
                .mapTo(linkedSetOf()) { it.id }

        /** Source-string logical keys that still need translation work. */
        val retransmitSourceKeys: Set<String>
            get() = sourceStrings.filter { it.change == Change.ADDED || it.change == Change.MODIFIED }
                .mapTo(linkedSetOf()) { it.logicalKey }
    }

    fun diff(previous: ScanManifest, current: ScanManifest): Result {
        val currentById = current.resources.associateBy { it.id }
        val previousIds = previous.resources.mapTo(hashSetOf()) { it.id }

        val resourceDeltas = mutableListOf<ResourceDelta>()
        previous.resources.forEach { old ->
            val new = currentById[old.id]
            if (new == null) {
                resourceDeltas += ResourceDelta(
                    id = old.id, name = old.name, change = Change.REMOVED,
                    previousFingerprint = fingerprint(old)
                )
            } else {
                val oldFingerprint = fingerprint(old)
                val newFingerprint = fingerprint(new)
                resourceDeltas += ResourceDelta(
                    id = old.id, name = new.name,
                    change = if (oldFingerprint == newFingerprint) Change.UNCHANGED else Change.MODIFIED,
                    previousFingerprint = oldFingerprint,
                    currentFingerprint = newFingerprint
                )
            }
        }
        current.resources.filter { it.id !in previousIds }.forEach { new ->
            resourceDeltas += ResourceDelta(
                id = new.id, name = new.name, change = Change.ADDED,
                currentFingerprint = fingerprint(new)
            )
        }

        val currentSourcesByKey = current.sourceStrings.associateBy(::sourceKey)
        val previousSourceKeys = previous.sourceStrings.mapTo(hashSetOf(), ::sourceKey)

        val sourceDeltas = mutableListOf<SourceStringDelta>()
        previous.sourceStrings.forEach { old ->
            val key = sourceKey(old)
            val new = currentSourcesByKey[key]
            if (new == null) {
                sourceDeltas += SourceStringDelta(
                    logicalKey = key, change = Change.REMOVED,
                    previousFingerprint = sourceFingerprint(old)
                )
            } else {
                val oldFingerprint = sourceFingerprint(old)
                val newFingerprint = sourceFingerprint(new)
                sourceDeltas += SourceStringDelta(
                    logicalKey = key,
                    change = if (oldFingerprint == newFingerprint) Change.UNCHANGED else Change.MODIFIED,
                    previousFingerprint = oldFingerprint,
                    currentFingerprint = newFingerprint
                )
            }
        }
        current.sourceStrings.filter { sourceKey(it) !in previousSourceKeys }.forEach { new ->
            sourceDeltas += SourceStringDelta(
                logicalKey = sourceKey(new), change = Change.ADDED,
                currentFingerprint = sourceFingerprint(new)
            )
        }

        return Result(resources = resourceDeltas, sourceStrings = sourceDeltas)
    }

    /** Content fingerprint; path is excluded because the stable ID already covers identity. */
    private fun fingerprint(item: ScanManifest.ResourceItem): String = digest(
        listOf(
            item.name, item.locale.orEmpty(), item.kind, item.value,
            item.translatable.toString(), item.formatted?.toString().orEmpty(),
            item.quantity.orEmpty(), item.hasMarkup.toString(), item.markupTags.joinToString(",")
        ).joinToString("\u0000")
    )

    private fun sourceKey(item: ScanManifest.SourceStringItem): String =
        "${item.path}\u0000${item.line}\u0000${item.attribute}"

    private fun sourceFingerprint(item: ScanManifest.SourceStringItem): String = digest(
        listOf(
            item.value, item.confidence, item.classification, item.reason,
            item.protectedTokens.joinToString(",")
        ).joinToString("\u0000")
    )

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
