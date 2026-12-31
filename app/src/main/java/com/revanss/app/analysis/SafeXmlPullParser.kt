package com.revanss.app.analysis

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.Reader
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory

/**
 * Bounded pull-style facade over the platform SAX parser.
 *
 * XML is parsed with DTDs and external entities disabled. Events are retained only
 * within strict document, event and text limits so the existing streaming codecs
 * can consume a deterministic event sequence without bundling a second XmlPull API.
 */
internal class SafeXmlPullParser {
    internal data class Attribute(val namespace: String, val name: String, val value: String)
    private data class Event(
        val type: Int,
        val name: String? = null,
        val namespace: String? = null,
        val text: String? = null,
        val attributes: List<Attribute> = emptyList()
    )

    private val events = mutableListOf<Event>()
    private var index = 0
    private var totalTextChars = 0
    private var depth = 0
    private var totalAttributes = 0

    val eventType: Int get() = events.getOrNull(index)?.type ?: START_DOCUMENT
    val name: String? get() = events[index].name
    val namespace: String? get() = events[index].namespace
    val text: String? get() = events[index].text

    fun setInput(reader: Reader) {
        check(events.isEmpty() && index == 0) { "XML input can only be set once." }
        val xml = readBoundedXml(reader)
        require(!DOCTYPE_REGEX.containsMatchIn(xml)) { "DOCTYPE declarations are not permitted." }
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
        }
        // Feature support differs between JAXP and Android's Expat. Unsupported features are
        // skipped: the DOCTYPE pre-scan and the entity resolver below remain the safety net.
        runCatching { factory.setFeature(FEATURE_EXTERNAL_GENERAL_ENTITIES, false) }
        runCatching { factory.setFeature(FEATURE_EXTERNAL_PARAMETER_ENTITIES, false) }
        val xmlReader = factory.newSAXParser().xmlReader
        runCatching { xmlReader.setFeature(FEATURE_EXTERNAL_GENERAL_ENTITIES, false) }
        runCatching { xmlReader.setFeature(FEATURE_EXTERNAL_PARAMETER_ENTITIES, false) }
        xmlReader.entityResolver = org.xml.sax.EntityResolver { _, systemId ->
            if (systemId != null) throw SAXException("External XML entities are not permitted.")
            InputSource()
        }
        val handler = object : DefaultHandler() {
            override fun startDocument() {
                append(Event(START_DOCUMENT))
            }

            override fun endDocument() {
                append(Event(END_DOCUMENT))
            }

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                depth++
                require(depth <= MAX_DEPTH) { "XML nesting exceeds the configured depth limit." }
                val normalizedName = localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')
                require(attributes.length <= MAX_ATTRIBUTES_PER_ELEMENT) { "XML element contains too many attributes." }
                totalAttributes += attributes.length
                require(totalAttributes <= MAX_ATTRIBUTES) { "XML document contains too many attributes." }
                val values = (0 until attributes.length).map { i ->
                    Attribute(
                        attributes.getURI(i).orEmpty(),
                        attributes.getLocalName(i).takeIf { it.isNotEmpty() }
                            ?: attributes.getQName(i).orEmpty().substringAfter(':'),
                        attributes.getValue(i)
                    )
                }
                append(Event(START_TAG, normalizedName, uri.orEmpty(), attributes = values))
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                depth--
                val normalizedName = localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')
                append(Event(END_TAG, normalizedName, uri.orEmpty()))
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (length <= 0) return
                totalTextChars += length
                require(totalTextChars <= MAX_TEXT_CHARS) { "XML text exceeds the configured character limit." }
                append(Event(TEXT, text = String(ch, start, length)))
            }

            override fun ignorableWhitespace(ch: CharArray, start: Int, length: Int) {
                characters(ch, start, length)
            }

            override fun processingInstruction(target: String?, data: String?) {
                // Processing instructions do not carry translatable content.
            }

            override fun error(exception: org.xml.sax.SAXParseException) { throw exception }
            override fun fatalError(exception: org.xml.sax.SAXParseException) { throw exception }
        }
        xmlReader.contentHandler = handler
        xmlReader.errorHandler = handler
        xmlReader.parse(InputSource(StringReader(xml)))
        if (events.lastOrNull()?.type != END_DOCUMENT) append(Event(END_DOCUMENT))
        index = 0
    }

    fun nextToken(): Int {
        if (index < events.lastIndex) index++
        return eventType
    }

    fun getAttributeValue(namespace: String?, name: String): String? {
        val expectedNamespace = namespace.orEmpty()
        return events[index].attributes.firstOrNull {
            it.namespace == expectedNamespace && it.name == name
        }?.value
    }

    /** All attributes of the current start tag, for lossless element replay. */
    fun getAttributes(): List<Attribute> = events[index].attributes

    private fun readBoundedXml(reader: Reader): String = buildString {
        val buffer = CharArray(8192)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            require(length <= MAX_INPUT_CHARS - count) { "XML document exceeds the configured character limit." }
            append(buffer, 0, count)
        }
    }

    private fun append(event: Event) {
        require(events.size < MAX_EVENTS) { "XML contains too many structural events." }
        events += event
    }

    companion object {
        const val START_DOCUMENT = 0
        const val END_DOCUMENT = 1
        const val START_TAG = 2
        const val END_TAG = 3
        const val TEXT = 4
        const val CDSECT = 5
        const val ENTITY_REF = 6

        private const val MAX_EVENTS = 500_000
        private const val MAX_DEPTH = 256
        private const val MAX_TEXT_CHARS = 10 * 1024 * 1024
        private const val MAX_INPUT_CHARS = 10 * 1024 * 1024
        private const val MAX_ATTRIBUTES_PER_ELEMENT = 1024
        private const val MAX_ATTRIBUTES = 200_000
        private const val FEATURE_EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities"
        private const val FEATURE_EXTERNAL_PARAMETER_ENTITIES = "http://xml.org/sax/features/external-parameter-entities"
        private val DOCTYPE_REGEX = Regex("<!\\s*DOCTYPE", RegexOption.IGNORE_CASE)
    }
}
