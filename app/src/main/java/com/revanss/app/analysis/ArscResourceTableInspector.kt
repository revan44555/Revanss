package com.revanss.app.analysis

import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.value.AttributeType
import com.reandroid.arsc.value.ResConfig
import com.reandroid.arsc.value.ResValueMap
import com.reandroid.arsc.value.ValueType
import java.io.ByteArrayInputStream
import java.util.concurrent.CancellationException

/** Bounded adapter around ARSCLib for read-only resources.arsc discovery. */
class ArscResourceTableInspector(
    private val maxTableBytes: Int = 64 * 1024 * 1024,
    private val maxResources: Int = 200_000,
    private val maxValues: Int = 500_000,
    private val maxDecodedCharacters: Int = 4 * 1024 * 1024
) {
    data class ComplexItem(val mapKeyId: Int, val valueType: String, val text: String?, val mapKeyName: String? = null)
    data class ResourceVariant(
        val configuration: String,
        val valueType: String,
        val text: String?,
        val mapKeyId: Int? = null,
        val mapKeyName: String? = null
    )
    data class Resource(
        val resourceId: String,
        val packageName: String?,
        val type: String?,
        val name: String?,
        val configurations: List<String>,
        val stringValues: List<String>,
        val complexItems: List<ComplexItem>,
        val variants: List<ResourceVariant> = emptyList()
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

    fun inspect(bytes: ByteArray, cancellationCheck: () -> Unit = {}): Report {
        if (bytes.isEmpty() || bytes.size > maxTableBytes) {
            throw ParseException("resources.arsc is empty or exceeds the configured size limit.")
        }
        cancellationCheck()
        val table = TableBlock()
        try {
            table.readBytes(ByteArrayInputStream(bytes))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw ParseException(
                "ARSCLib could not decode resources.arsc: " + (error.message ?: "invalid table"),
                error
            )
        }
        cancellationCheck()

        val resources = mutableListOf<Resource>()
        val warnings = mutableListOf<String>()
        var totalValues = 0
        var totalStringValues = 0
        var totalCharacters = 0
        var complexCount = 0
        var budgetReached = false
        val iterator = table.resources
        while (iterator.hasNext() && !budgetReached) {
            cancellationCheck()
            if (resources.size >= maxResources) {
                addWarning(warnings, "Resource count limit reached; inventory is partial.")
                break
            }
            val resource = iterator.next()
            val configurations = mutableListOf<String>()
            val scalarValues = mutableListOf<String>()
            val complexItems = mutableListOf<ComplexItem>()
            val variants = mutableListOf<ResourceVariant>()
            val entries = resource.iterator()
            while (entries.hasNext() && !budgetReached) {
                cancellationCheck()
                val entry = entries.next()
                val resConfig = entry.resConfig
                // ARSCLib renders the default config as "[DEFAULT]", so derive the label explicitly.
                val config = when {
                    resConfig == null -> "unknown"
                    resConfig.isDefault() -> "default"
                    else -> resConfig.qualifiers.ifBlank { "unknown" }
                }
                configurations += config

                val value = entry.resValue
                if (value != null) {
                    val valueType = value.valueType
                    if (valueType == ValueType.STRING || valueType?.isReference() == true) {
                        if (totalValues >= maxValues) {
                            addWarning(warnings, "Decoded value budget reached; resource inventory is partial.")
                            budgetReached = true
                        } else {
                            val text = if (valueType == ValueType.STRING) {
                                value.getValueAsString()
                            } else {
                                resolveStringReference(table, value.data, resConfig)
                            }
                            val fitsCharacterBudget = text == null ||
                                text.length <= maxDecodedCharacters - totalCharacters
                            if (!fitsCharacterBudget) {
                                addWarning(warnings, "A resource string exceeded the decoded-character budget and was skipped.")
                            }
                            val retainedText = text.takeIf { fitsCharacterBudget }
                            variants += ResourceVariant(config, valueType?.name ?: "unknown", retainedText)
                            totalValues++
                            if (retainedText != null) {
                                totalCharacters += retainedText.length
                                totalStringValues++
                                if (retainedText !in scalarValues) scalarValues += retainedText
                            }
                        }
                    }
                }

                val maps = entry.resValueMapArray
                if (maps != null && maps.size() > 0) {
                    complexCount++
                    for (map in maps) {
                        cancellationCheck()
                        if (totalValues >= maxValues) {
                            addWarning(warnings, "Decoded value budget reached; resource inventory is partial.")
                            budgetReached = true
                            break
                        }
                        val valueType = map.valueType
                        val text = when {
                            valueType == ValueType.STRING -> map.getValueAsString()
                            valueType?.isReference() == true -> resolveStringReference(table, map.data, resConfig)
                            else -> null
                        }
                        val fitsCharacterBudget = text == null ||
                            text.length <= maxDecodedCharacters - totalCharacters
                        if (!fitsCharacterBudget) {
                            addWarning(warnings, "A resource string exceeded the decoded-character budget and was skipped.")
                        }
                        val retainedText = text.takeIf { fitsCharacterBudget }
                        val mapKeyName = arscMapKeyName(resource.type, map.nameId)
                        val candidate = ResourceVariant(config, valueType?.name ?: "unknown", retainedText, map.nameId, mapKeyName)
                        variants += candidate
                        complexItems += ComplexItem(map.nameId, candidate.valueType, retainedText, mapKeyName)
                        totalValues++
                        if (retainedText != null) {
                            totalCharacters += retainedText.length
                            totalStringValues++
                        }
                    }
                }
            }
            resources += Resource(
                resourceId = "0x%08x".format(resource.resourceId),
                packageName = resource.packageName,
                type = resource.type,
                name = resource.name,
                configurations = configurations.distinct(),
                stringValues = scalarValues,
                complexItems = complexItems,
                variants = variants
            )
        }

        if (table.size() == 0) addWarning(warnings, "Resource table contains no package blocks.")
        return Report(resources, resources.size, totalStringValues, complexCount, warnings.distinct())
    }

    private fun addWarning(warnings: MutableList<String>, message: String) {
        if (warnings.size < MAX_WARNINGS && message !in warnings) warnings += message
    }

    private fun resolveStringReference(table: TableBlock, resourceId: Int, config: ResConfig?): String? {
        return try {
            val matches = if (config == null) table.resolveReference(resourceId)
                else table.resolveReferenceWithConfig(resourceId, config)
            matches.firstNotNullOfOrNull { entry ->
                val value = entry.resValue
                if (value?.valueType == ValueType.STRING) value.getValueAsString() else null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private companion object { const val MAX_WARNINGS = 100 }
}

/** Converts ARSCLib complex-map keys into stable localization metadata where semantics are known. */
internal fun arscMapKeyName(resourceType: String?, mapKeyId: Int): String? {
    return when (resourceType) {
        "plurals" -> AttributeType.valueOf(mapKeyId)?.takeIf { it.isPlural() }?.getName()
        "array" -> {
            val map = ResValueMap().apply { setNameId(mapKeyId) }
            map.getArrayIndex().takeIf { it > 0 }?.let { "item_" + (it - 1) }
        }
        else -> null
    }
}
