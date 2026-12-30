package com.revanss.app.analysis

import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Secure, read-only parser for Android values XML resources. */
class ValuesResourceParser {
    data class Entry(
        val name: String,
        val kind: Kind,
        val value: String,
        val translatable: Boolean,
        val formatted: Boolean?,
        val quantity: String? = null,
        val hasMarkup: Boolean = false,
        val markupTags: List<String> = emptyList()
    )

    enum class Kind { STRING, STRING_ARRAY, INTEGER_ARRAY, PLURAL }

    fun parse(input: InputStream): List<Entry> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            // Use the standard property URIs as strings: Android's XMLConstants
            // stubs do not expose these constants on every supported API level.
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val document = factory.newDocumentBuilder().parse(input)
        val root = document.documentElement
        require(root.tagName == "resources") { "Expected a <resources> root element." }

        val result = mutableListOf<Entry>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val element = node as Element
            val name = element.getAttribute("name")
            if (name.isBlank()) continue
            val translatable = element.getAttribute("translatable").lowercase() != "false"
            val formatted = when (element.getAttribute("formatted").lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }

            when (element.tagName) {
                "string" -> result += Entry(
                    name, Kind.STRING, element.textContent.orEmpty(), translatable,
                    formatted, hasMarkup = hasElementChild(element), markupTags = elementTags(element)
                )
                "string-array", "integer-array" -> {
                    val kind = if (element.tagName == "integer-array") {
                        Kind.INTEGER_ARRAY
                    } else {
                        Kind.STRING_ARRAY
                    }
                    val values = childElements(element).filter { it.tagName == "item" }
                    values.forEachIndexed { itemIndex, item ->
                        result += Entry(
                            name = "$name[$itemIndex]",
                            kind = kind,
                            value = item.textContent.orEmpty(),
                            translatable = translatable && kind != Kind.INTEGER_ARRAY,
                            formatted = formatted,
                            hasMarkup = hasElementChild(item),
                            markupTags = elementTags(item)
                        )
                    }
                }
                "plurals" -> childElements(element).filter { it.tagName == "item" }.forEach { item ->
                    result += Entry(
                        name = name,
                        kind = Kind.PLURAL,
                        value = item.textContent.orEmpty(),
                        translatable = translatable,
                        formatted = formatted,
                        quantity = item.getAttribute("quantity"),
                        hasMarkup = hasElementChild(item),
                        markupTags = elementTags(item)
                    )
                }
            }
        }
        return result
    }

    private fun childElements(parent: Element): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node.nodeType == Node.ELEMENT_NODE) result += node as Element
        }
        return result
    }

    private fun hasElementChild(element: Element): Boolean =
        childElements(element).isNotEmpty()

    private fun elementTags(element: Element): List<String> =
        childElements(element).flatMap { child -> listOf(child.tagName) + elementTags(child) }
}
