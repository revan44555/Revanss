package com.revanss.app.analysis

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale

@Entity(
    tableName = "glossary_entries",
    indices = [Index(value = ["sourceLocale", "targetLocale", "status"])]
)
data class GlossaryEntity(
    @PrimaryKey val id: String,
    val sourceLocale: String,
    val targetLocale: String,
    val sourceTerm: String,
    val targetTerm: String,
    val category: String,
    val definition: String,
    val context: String,
    val preserveAsIs: Boolean,
    val grammaticalNotes: String,
    val forbiddenVariants: String,
    val caseSensitive: Boolean,
    val status: String,
    val version: Int
)

/** Explicit mapping keeps the Room schema independent from the glossary engine model. */
internal object GlossaryEntityMapper {
    fun fromEntry(entry: GlossaryEngine.Entry) = GlossaryEntity(
        id = entry.id,
        sourceLocale = canonical(entry.sourceLocale),
        targetLocale = canonical(entry.targetLocale),
        sourceTerm = entry.sourceTerm,
        targetTerm = entry.targetTerm,
        category = entry.category,
        definition = entry.definition,
        context = entry.context,
        preserveAsIs = entry.preserveAsIs,
        grammaticalNotes = entry.grammaticalNotes,
        forbiddenVariants = encodeVariants(entry.forbiddenVariants),
        caseSensitive = entry.caseSensitive,
        status = entry.status.name,
        version = entry.version
    )

    fun toEntry(entity: GlossaryEntity) = GlossaryEngine.Entry(
        id = entity.id,
        sourceLocale = entity.sourceLocale,
        targetLocale = entity.targetLocale,
        sourceTerm = entity.sourceTerm,
        targetTerm = entity.targetTerm,
        category = entity.category,
        definition = entity.definition,
        context = entity.context,
        preserveAsIs = entity.preserveAsIs,
        grammaticalNotes = entity.grammaticalNotes,
        forbiddenVariants = decodeVariants(entity.forbiddenVariants),
        caseSensitive = entity.caseSensitive,
        status = runCatching { GlossaryEngine.Status.valueOf(entity.status) }
            .getOrDefault(GlossaryEngine.Status.DRAFT),
        version = entity.version
    )

    private fun canonical(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    /** Newline-delimited with backslash escaping; lossless for arbitrary terms. */
    internal fun encodeVariants(variants: List<String>): String =
        variants.joinToString("\n") { it.replace("\\", "\\\\").replace("\n", "\\n") }

    internal fun decodeVariants(raw: String): List<String> {
        if (raw.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0
        while (index < raw.length) {
            when (raw[index]) {
                '\\' -> {
                    if (index + 1 < raw.length) {
                        when (raw[index + 1]) {
                            'n' -> current.append('\n')
                            '\\' -> current.append('\\')
                            else -> current.append(raw[index + 1])
                        }
                        index += 2
                    } else {
                        current.append('\\')
                        index++
                    }
                }
                '\n' -> {
                    result += current.toString()
                    current.clear()
                    index++
                }
                else -> {
                    current.append(raw[index])
                    index++
                }
            }
        }
        result += current.toString()
        return result
    }
}
