package com.revanss.app.analysis

import java.io.StringReader
import java.io.StringWriter

/**
 * Non-destructive merge of a resource patch plan into existing target-locale
 * values XML. Existing entries are preserved verbatim unless the plan replaces
 * them; nothing is deleted. The original document is returned as a backup so
 * every change is reversible, and a change report lists added/updated entries.
 * Android values attributes are no-namespace in practice; namespaced attributes
 * on <plurals> wrappers are rejected rather than silently dropped.
 */
class ResourceMergeEngine {
    data class Change(val key: String, val kind: String, val oldValue: String?, val newValue: String)

    data class MergeResult(
        val mergedXml: String,
        val backupXml: String?,
        val added: List<Change>,
        val updated: List<Change>,
        val preserved: List<String>,
        val applied: Boolean
    )

    private data class RawElement(
        val tag: String,
        val name: String,
        val attributes: List<SafeXmlPullParser.Attribute>,
        val xml: String,
        val text: String
    )

    private data class ParsedValues(
        val strings: LinkedHashMap<String, RawElement> = linkedMapOf(),
        val arrays: LinkedHashMap<String, RawElement> = linkedMapOf(),
        val plurals: LinkedHashMap<String, Pair<List<SafeXmlPullParser.Attribute>, LinkedHashMap<String, RawElement>>> = linkedMapOf()
    )

    fun merge(existingXml: String?, plan: ResourcePatchPlanner.PatchPlan): MergeResult {
        val parsed = existingXml?.let { parseValues(it) } ?: ParsedValues()
        if (!plan.canDeliver) {
            return MergeResult(
                mergedXml = existingXml ?: emptyDocument(),
                backupXml = existingXml,
                added = emptyList(),
                updated = emptyList(),
                preserved = preservedKeys(parsed, emptySet(), emptySet(), emptyMap()),
                applied = false
            )
        }
        val added = mutableListOf<Change>()
        val updated = mutableListOf<Change>()
        val touchedStrings = mutableSetOf<String>()
        val touchedArrays = mutableSetOf<String>()
        val touchedPlurals = mutableMapOf<String, MutableSet<String>>()
        val ready = plan.readyEntries

        ready.filter { it.kind != "STRING_ARRAY" && it.kind != "PLURAL" }.forEach { entry ->
            val existing = parsed.strings[entry.name]
            val attrs = existing?.attributes ?: scalarAttributes(entry)
            val newXml = serializeElement("string", attrs, entry.targetValue)
            if (existing == null) {
                added += Change(entry.name, "string", null, entry.targetValue)
            } else if (existing.text != entry.targetValue) {
                updated += Change(entry.name, "string", existing.text, entry.targetValue)
            }
            parsed.strings[entry.name] = RawElement("string", entry.name, attrs, newXml, entry.targetValue)
            touchedStrings += entry.name
        }

        ready.filter { it.kind == "STRING_ARRAY" }.groupBy { baseName(it.name) }.forEach { (name, items) ->
            val existing = parsed.arrays[name]
            val attrs = existing?.attributes
                ?: listOf(SafeXmlPullParser.Attribute("", "name", name))
            val newXml = serializeArray(attrs, items)
            val summary = items.joinToString(" | ") { it.targetValue }
            if (existing == null) {
                added += Change(name, "string-array", null, summary)
            } else if (existing.text != summary) {
                updated += Change(name, "string-array", existing.text, summary)
            }
            parsed.arrays[name] = RawElement("string-array", name, attrs, newXml, summary)
            touchedArrays += name
        }

        ready.filter { it.kind == "PLURAL" }.groupBy { it.name }.forEach { (name, items) ->
            val existingPlural = parsed.plurals[name]
            val attrs = existingPlural?.first
                ?: listOf(SafeXmlPullParser.Attribute("", "name", name))
            val itemMap = existingPlural?.second?.let { LinkedHashMap(it) } ?: linkedMapOf()
            items.forEach { entry ->
                val quantity = entry.quantity.orEmpty()
                val existingItem = itemMap[quantity]
                val itemAttrs = existingItem?.attributes
                    ?: listOf(SafeXmlPullParser.Attribute("", "quantity", quantity))
                val newXml = serializeElement("item", itemAttrs, entry.targetValue)
                val key = "$name:$quantity"
                if (existingItem == null) {
                    added += Change(key, "plural", null, entry.targetValue)
                } else if (existingItem.text != entry.targetValue) {
                    updated += Change(key, "plural", existingItem.text, entry.targetValue)
                }
                itemMap[quantity] = RawElement("item", name, itemAttrs, newXml, entry.targetValue)
                touchedPlurals.getOrPut(name) { mutableSetOf() } += quantity
            }
            parsed.plurals[name] = attrs to itemMap
        }

        return MergeResult(
            mergedXml = render(parsed),
            backupXml = existingXml,
            added = added,
            updated = updated,
            preserved = preservedKeys(parsed, touchedStrings, touchedArrays, touchedPlurals),
            applied = true
        )
    }

    private fun parseValues(xml: String): ParsedValues {
        val parser = SafeXmlPullParser().apply { setInput(StringReader(xml)) }
        val result = ParsedValues()
        var event = parser.eventType
        while (event != SafeXmlPullParser.START_TAG && event != SafeXmlPullParser.END_DOCUMENT) {
            event = parser.nextToken()
        }
        require(event == SafeXmlPullParser.START_TAG && parser.name == "resources") {
            "Expected a <resources> root element."
        }
        while (true) {
            when (parser.nextToken()) {
                SafeXmlPullParser.END_DOCUMENT -> return result
                SafeXmlPullParser.END_TAG -> if (parser.name == "resources") return result
                SafeXmlPullParser.START_TAG -> when (parser.name) {
                    "string" -> {
                        val element = readElement(parser)
                        result.strings[element.name] = element
                    }
                    "string-array" -> {
                        val element = readElement(parser)
                        result.arrays[element.name] = element
                    }
                    "plurals" -> readPlurals(parser, result)
                    else -> skipElement(parser)
                }
                else -> Unit
            }
        }
        return result
    }

    /** Replays the current element (start tag through end tag) into a standalone XML string. */
    private fun readElement(parser: SafeXmlPullParser): RawElement {
        val tag = parser.name!!
        val namespace = parser.namespace.orEmpty()
        val name = parser.getAttributeValue(null, "name").orEmpty()
        val attributes = parser.getAttributes()
        val writer = StringWriter()
        val text = StringBuilder()
        val serializer = SafeXmlSerializer().apply { setOutput(writer) }
        serializer.startTag(namespace, tag)
        attributes.forEach { serializer.attribute(it.namespace, it.name, it.value) }
        var depth = 0
        while (true) {
            when (parser.nextToken()) {
                SafeXmlPullParser.START_TAG -> {
                    depth++
                    serializer.startTag(parser.namespace.orEmpty(), parser.name!!)
                    parser.getAttributes().forEach { serializer.attribute(it.namespace, it.name, it.value) }
                }
                SafeXmlPullParser.END_TAG -> {
                    if (depth == 0) {
                        serializer.endTag(namespace, tag)
                        serializer.endDocument()
                        serializer.flush()
                        return RawElement(tag, name, attributes, writer.toString(), text.toString())
                    }
                    depth--
                    serializer.endTag(parser.namespace.orEmpty(), parser.name!!)
                }
                SafeXmlPullParser.TEXT -> {
                    val value = parser.text.orEmpty()
                    text.append(value)
                    serializer.text(value)
                }
                SafeXmlPullParser.END_DOCUMENT -> error("Unexpected end of document in <$tag>.")
                else -> Unit
            }
        }
    }

    private fun readPlurals(parser: SafeXmlPullParser, result: ParsedValues) {
        val name = parser.getAttributeValue(null, "name").orEmpty()
        val attributes = parser.getAttributes()
        val items = linkedMapOf<String, RawElement>()
        while (true) {
            when (parser.nextToken()) {
                SafeXmlPullParser.END_DOCUMENT -> return
                SafeXmlPullParser.END_TAG -> if (parser.name == "plurals") {
                    result.plurals[name] = attributes to items
                    return
                }
                SafeXmlPullParser.START_TAG -> if (parser.name == "item") {
                    val quantity = parser.getAttributeValue(null, "quantity").orEmpty()
                    items[quantity] = readElement(parser)
                } else {
                    skipElement(parser)
                }
                else -> Unit
            }
        }
    }

    private fun skipElement(parser: SafeXmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.nextToken()) {
                SafeXmlPullParser.START_TAG -> depth++
                SafeXmlPullParser.END_TAG -> depth--
                SafeXmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun serializeElement(
        tag: String,
        attributes: List<SafeXmlPullParser.Attribute>,
        text: String
    ): String {
        val writer = StringWriter()
        SafeXmlSerializer().apply {
            setOutput(writer)
            startTag("", tag)
            attributes.forEach { attribute(it.namespace, it.name, it.value) }
            text(text)
            endTag("", tag)
            endDocument()
            flush()
        }
        return writer.toString()
    }

    private fun serializeArray(
        attributes: List<SafeXmlPullParser.Attribute>,
        items: List<ResourcePatchPlanner.PatchEntry>
    ): String {
        val writer = StringWriter()
        SafeXmlSerializer().apply {
            setOutput(writer)
            startTag("", "string-array")
            attributes.forEach { attribute(it.namespace, it.name, it.value) }
            items.sortedBy { arrayIndex(it.name) }.forEach { item ->
                startTag("", "item")
                text(item.targetValue)
                endTag("", "item")
            }
            endTag("", "string-array")
            endDocument()
            flush()
        }
        return writer.toString()
    }

    private fun render(parsed: ParsedValues): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        append("<resources>")
        parsed.strings.values.forEach { append(it.xml) }
        parsed.arrays.values.forEach { append(it.xml) }
        parsed.plurals.values.forEach { (attributes, items) ->
            append("<plurals")
            attributes.forEach { attribute ->
                require(attribute.namespace.isEmpty()) { "Namespaced plurals attributes are not supported." }
                append(" ${attribute.name}=\"${escapeAttribute(attribute.value)}\"")
            }
            append(">")
            items.values.forEach { append(it.xml) }
            append("</plurals>")
        }
        append("</resources>")
    }

    private fun preservedKeys(
        parsed: ParsedValues,
        touchedStrings: Set<String>,
        touchedArrays: Set<String>,
        touchedPlurals: Map<String, Set<String>>
    ): List<String> = buildList {
        parsed.strings.keys.filter { it !in touchedStrings }.forEach { add("string:$it") }
        parsed.arrays.keys.filter { it !in touchedArrays }.forEach { add("array:$it") }
        parsed.plurals.forEach { (name, pair) ->
            val touched = touchedPlurals[name].orEmpty()
            pair.second.keys.filter { it !in touched }.forEach { add("plural:$name:$it") }
        }
    }

    private fun scalarAttributes(entry: ResourcePatchPlanner.PatchEntry): List<SafeXmlPullParser.Attribute> =
        buildList {
            add(SafeXmlPullParser.Attribute("", "name", entry.name))
            if (entry.formatted == false) add(SafeXmlPullParser.Attribute("", "formatted", "false"))
        }

    private fun baseName(name: String): String = name.substringBeforeLast('[', name)

    private fun arrayIndex(name: String): Int =
        Regex("\\[(\\d+)\\]$").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private fun escapeAttribute(value: String): String = buildString {
        value.forEach { char ->
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(char)
            }
        }
    }

    private fun emptyDocument(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><resources/>"
}
