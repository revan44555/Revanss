package com.revanss.app.analysis

import java.security.MessageDigest

/**
 * Deterministic, machine-readable inventory for downstream translation and QA stages.
 * Resource IDs identify logical Android resource keys across locale-qualified folders.
 */
data class ScanManifest(
    val schemaVersion: Int = 2,
    val resources: List<ResourceItem>,
    val sourceStrings: List<SourceStringItem>
) {
    data class ResourceItem(
        val id: String,
        val path: String,
        val locale: String?,
        val name: String,
        val kind: String,
        val value: String,
        val translatable: Boolean,
        val formatted: Boolean?,
        val quantity: String?,
        val hasMarkup: Boolean,
        val markupTags: List<String> = emptyList()
    ) {
        val configuration: String
            get() = AndroidLocaleQualifier.configurationFromPath(path)
    }

    data class SourceStringItem(
        val id: String,
        val path: String,
        val line: Int,
        val attribute: String,
        val value: String,
        val confidence: String,
        val classification: String,
        val reason: String,
        val protectedTokens: List<String> = emptyList()
    )

    /** Emits UTF-8-safe JSON without requiring a runtime serialization dependency. */
    fun toJson(): String = buildString {
        append("{")
        append("\"schemaVersion\":").append(schemaVersion).append(",")
        append("\"resources\":[")
        resources.forEachIndexed { index, item ->
            if (index > 0) append(",")
            append("{")
            field("id", item.id); append(",")
            field("path", item.path); append(",")
            nullableField("locale", item.locale); append(",")
            field("name", item.name); append(",")
            field("kind", item.kind); append(",")
            field("value", item.value); append(",")
            append("\"translatable\":").append(item.translatable).append(",")
            append("\"formatted\":").append(item.formatted?.toString() ?: "null").append(",")
            nullableField("quantity", item.quantity); append(",")
            append("\"hasMarkup\":").append(item.hasMarkup).append(",")
            append("\"markupTags\":[")
            item.markupTags.forEachIndexed { tagIndex, tag ->
                if (tagIndex > 0) append(",")
                append(quote(tag))
            }
            append("]")
            append("}")
        }
        append("],\"sourceStrings\":[")
        sourceStrings.forEachIndexed { index, item ->
            if (index > 0) append(",")
            append("{")
            field("id", item.id); append(",")
            field("path", item.path); append(",")
            append("\"line\":").append(item.line).append(",")
            field("attribute", item.attribute); append(",")
            field("value", item.value); append(",")
            field("confidence", item.confidence); append(",")
            field("classification", item.classification); append(",")
            field("reason", item.reason); append(",")
            append("\"protectedTokens\":[")
            item.protectedTokens.forEachIndexed { tokenIndex, token ->
                if (tokenIndex > 0) append(",")
                append(quote(token))
            }
            append("]")
            append("}")
        }
        append("]}")
    }

    private fun StringBuilder.field(name: String, value: String) {
        append(quote(name)).append(":").append(quote(value))
    }

    private fun StringBuilder.nullableField(name: String, value: String?) {
        append(quote(name)).append(":").append(value?.let(::quote) ?: "null")
    }

    private fun quote(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    companion object {
        fun resourceId(logicalKey: String): String = "res-" + digest(logicalKey)
        fun sourceStringId(path: String, line: Int, attribute: String, value: String): String =
            "src-" + digest("$path\u0000$line\u0000$attribute\u0000$value")

        private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
    }
}
