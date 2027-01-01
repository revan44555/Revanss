package com.revanss.app.analysis

import java.io.Writer

/** Deterministic XML 1.0 writer for the TMX/XLIFF exporters. */
internal class SafeXmlSerializer {
    private val prefixes = linkedMapOf(XML_NAMESPACE to "xml")
    private val declared = mutableSetOf<String>()
    private val elements = ArrayDeque<String>()
    private var output: Writer? = null
    private var openStartTag = false

    fun setOutput(writer: Writer): SafeXmlSerializer { output = writer; return this }

    fun setPrefix(prefix: String, namespace: String): SafeXmlSerializer {
        require(prefix.isEmpty() || prefix.matches(Regex("[A-Za-z_][A-Za-z0-9._-]*")))
        require(namespace.isNotBlank())
        require((prefix != "xml" || namespace == XML_NAMESPACE) && (namespace != XML_NAMESPACE || prefix == "xml")) {
            "The reserved xml prefix can only be used with the XML namespace."
        }
        require(prefixes.none { (existingNamespace, existingPrefix) ->
            existingNamespace != namespace && existingPrefix == prefix
        }) { "An XML namespace prefix cannot be assigned to multiple namespaces." }
        prefixes[namespace] = prefix
        return this
    }

    fun startDocument(encoding: String, standalone: Boolean): SafeXmlSerializer {
        require(encoding.equals("UTF-8", true)) { "Only UTF-8 XML output is supported." }
        sink().write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"" + (if (standalone) "yes" else "no") + "\"?>")
        return this
    }

    fun startTag(namespace: String, name: String): SafeXmlSerializer {
        require(isName(name)) { "Invalid XML element name." }
        closeStartTag()
        val prefix = prefixes[namespace].orEmpty()
        val qualified = if (prefix.isEmpty()) name else "$prefix:$name"
        sink().write("<$qualified")
        if (namespace.isNotEmpty() && namespace != XML_NAMESPACE && declared.add(namespace)) {
            val declaration = if (prefix.isEmpty()) "xmlns" else "xmlns:$prefix"
            sink().write(" $declaration=\"" + escapeAttribute(namespace) + "\"")
        }
        elements.addLast(qualified)
        openStartTag = true
        return this
    }

    fun attribute(namespace: String, name: String, value: String): SafeXmlSerializer {
        check(openStartTag) { "Attributes must immediately follow a start tag." }
        require(isName(name)) { "Invalid XML attribute name." }
        val prefix = if (namespace.isEmpty()) "" else prefixes[namespace]
            ?: throw IllegalArgumentException("Unregistered XML attribute namespace.")
        val qualified = if (prefix.isEmpty()) name else "$prefix:$name"
        sink().write(" $qualified=\"" + escapeAttribute(value) + "\"")
        return this
    }

    /**
     * Declares a registered namespace on the currently open start tag. Needed when the root
     * element is unqualified but its attributes use a prefixed namespace (e.g. android:name).
     */
    fun declareNamespace(namespace: String): SafeXmlSerializer {
        check(openStartTag) { "Namespace declarations must follow a start tag." }
        require(namespace.isNotEmpty() && namespace != XML_NAMESPACE) { "Invalid namespace declaration." }
        val prefix = prefixes[namespace] ?: throw IllegalArgumentException("Unregistered XML namespace.")
        if (declared.add(namespace)) {
            val declaration = if (prefix.isEmpty()) "xmlns" else "xmlns:$prefix"
            sink().write(" $declaration=\"" + escapeAttribute(namespace) + "\"")
        }
        return this
    }

    fun text(value: String): SafeXmlSerializer {
        closeStartTag()
        sink().write(escape(value, attribute = false))
        return this
    }

    fun endTag(namespace: String, name: String): SafeXmlSerializer {
        require(elements.isNotEmpty()) { "No XML element is open." }
        val qualified = elements.removeLast()
        val prefix = prefixes[namespace].orEmpty()
        val expected = if (prefix.isEmpty()) name else "$prefix:$name"
        require(qualified == expected) { "Mismatched XML closing tag." }
        if (openStartTag) { sink().write("/>"); openStartTag = false }
        else sink().write("</$qualified>")
        return this
    }

    fun endDocument(): SafeXmlSerializer {
        check(elements.isEmpty()) { "XML document has unclosed elements." }
        return this
    }

    fun flush() {
        check(elements.isEmpty()) { "XML document has unclosed elements." }
        sink().flush()
    }

    private fun closeStartTag() {
        if (openStartTag) { sink().write(">"); openStartTag = false }
    }

    private fun sink(): Writer = output ?: error("XML output has not been configured.")

    private fun escapeAttribute(value: String): String = escape(value, attribute = true)

    private fun escape(value: String, attribute: Boolean): String = buildString(value.length) {
        var offset = 0
        while (offset < value.length) {
            val codePoint = value.codePointAt(offset)
            require(isXmlCodePoint(codePoint)) { "XML content contains a character that is not legal in XML 1.0." }
            when (codePoint) {
                '&'.code -> append("&amp;")
                '<'.code -> append("&lt;")
                '>'.code -> append("&gt;")
                '"'.code -> if (attribute) append("&quot;") else append('"')
                '\''.code -> if (attribute) append("&apos;") else append('\'')
                else -> appendCodePoint(codePoint)
            }
            offset += Character.charCount(codePoint)
        }
    }

    private fun isXmlCodePoint(codePoint: Int): Boolean =
        codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD ||
            codePoint in 0x20..0xD7FF || codePoint in 0xE000..0xFFFD ||
            codePoint in 0x10000..0x10FFFF

    private fun isName(value: String): Boolean = value.matches(Regex("[A-Za-z_][A-Za-z0-9._-]*"))

    private companion object {
        const val XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace"
    }
}
