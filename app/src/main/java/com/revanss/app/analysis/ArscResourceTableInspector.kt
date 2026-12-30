package com.revanss.app.analysis

import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.value.ValueType
import java.io.ByteArrayInputStream

/** Bounded adapter around ARSCLib for read-only resources.arsc discovery. */
class ArscResourceTableInspector(
    private val maxTableBytes: Int = 64 * 1024 * 1024,
    private val maxResources: Int = 200_000,
    private val maxValues: Int = 500_000,
    private val maxDecodedCharacters: Int = 4 * 1024 * 1024
) {
    data class ComplexItem(val mapKeyId: Int, val valueType: String, val text: String?)
    data class Resource(
        val resourceId: String,
        val packageName: String?,
        val type: String?,
        val name: String?,
        val configurations: List<String>,
        val stringValues: List<String>,
        val complexItems: List<ComplexItem>
    )
    data class Report(
        val resources: List<Resource>,
        val resourceCount: Int,
        val stringValueCount: Int,
        val complexEntryCount: Int,
        val warnings: List<String>
    )
    class ParseException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

    init {
        require(maxTableBytes > 0 && maxResources > 0 && maxValues > 0 && maxDecodedCharacters > 0)
    }

    fun inspect(bytes: ByteArray): Report {
        if (bytes.isEmpty() || bytes.size > maxTableBytes) {
            throw ParseException("resources.arsc is empty or exceeds the configured size limit.")
        }
        val table = TableBlock()
        try {
            table.readBytes(ByteArrayInputStream(bytes))
        } catch (error: Exception) {
            throw ParseException(
                "ARSCLib could not decode resources.arsc: " + (error.message ?: "invalid table"),
                error
            )
        }

        val resources = mutableListOf<Resource>()
        val warnings = mutableListOf<String>()
        var totalValues = 0
        var totalCharacters = 0
        var complexCount = 0
        val iterator = table.resources
        while (iterator.hasNext()) {
            if (resources.size >= maxResources) {
                warnings += "Resource count limit reached; inventory is partial."
                break
            }
            val resource = iterator.next()
            val configurations = mutableListOf<String>()
            val scalarValues = mutableListOf<String>()
            val complexItems = mutableListOf<ComplexItem>()
            val entries = resource.iterator()
            while (entries.hasNext()) {
                val entry = entries.next()
                val config = entry.resConfig
                configurations += config?.toString()?.ifBlank { "default" } ?: "unknown"

                val value = entry.resValue
                if (value != null && value.valueType == ValueType.STRING) {
                    val text = value.getValueAsString().orEmpty()
                    if (appendValue(text, scalarValues, warnings, totalCharacters)) {
                        totalValues++
                        totalCharacters += text.length
                    }
                }

                val maps = entry.resValueMapArray
                if (maps != null && maps.size() > 0) {
                    complexCount++
                    for (map in maps) {
                        if (totalValues >= maxValues || totalCharacters >= maxDecodedCharacters) {
                            warnings += "Decoded value budget reached; resource inventory is partial."
                            break
                        }
                        val valueType = map.valueType
                        val text = when {
                            valueType == ValueType.STRING -> map.getValueAsString()
                            valueType?.isReference() == true -> resolveStringReference(table, map.data)
                            else -> null
                        }
                        if (text != null && text.length <= maxDecodedCharacters - totalCharacters) {
                            complexItems += ComplexItem(map.nameId, valueType?.name ?: "unknown", text)
                            totalValues++
                            totalCharacters += text.length
                        } else {
                            complexItems += ComplexItem(map.nameId, valueType?.name ?: "unknown", null)
                        }
                    }
                }
                if (totalValues >= maxValues || totalCharacters >= maxDecodedCharacters) {
                    warnings += "Decoded value budget reached; resource inventory is partial."
                    break
                }
            }
            resources += Resource(
                resourceId = "0x%08x".format(resource.resourceId),
                packageName = resource.packageName,
                type = resource.type,
                name = resource.name,
                configurations = configurations.distinct(),
                stringValues = scalarValues,
                complexItems = complexItems
            )
        }

        if (table.size() == 0) warnings += "Resource table contains no package blocks."
        return Report(resources, resources.size, totalValues, complexCount, warnings.distinct())
    }

    private fun appendValue(
        value: String,
        destination: MutableList<String>,
        warnings: MutableList<String>,
        decodedCharacters: Int
    ): Boolean {
        if (value.length > maxDecodedCharacters - decodedCharacters) {
            warnings += "A resource string exceeded the decoded-character budget and was skipped."
            return false
        }
        if (value !in destination) destination += value
        return true
    }

    private fun resolveStringReference(table: TableBlock, resourceId: Int): String? =
        runCatching {
            table.resolveReference(resourceId).firstNotNullOfOrNull { entry ->
                val value = entry.resValue
                if (value?.valueType == ValueType.STRING) value.getValueAsString() else null
            }
        }.getOrNull()
}
