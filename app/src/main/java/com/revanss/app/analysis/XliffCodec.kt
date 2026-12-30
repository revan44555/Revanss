package com.revanss.app.analysis

import org.kxml2.io.KXmlParser
import org.kxml2.io.KXmlSerializer
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.io.StringWriter
import java.security.MessageDigest
import java.util.Locale

/** Conservative XLIFF 1.2 plain-text adapter. Inline-code units are skipped, imports are Draft. */
object XliffCodec {
    data class ImportResult(val segments: List<TranslationMemoryEngine.Segment>, val skippedUnits: Int, val warnings: List<String>)
    private data class TextValue(val text: String, val inline: Boolean)
    private data class UnitData(
        val id: String, val resourceName: String, val resourceKind: String, val translate: Boolean,
        val source: TextValue?, val target: TextValue?, val properties: Map<String, String>
    )

    fun decode(bytes: ByteArray): String {
        require(bytes.size <= MAX_BYTES) { "XLIFF document exceeds the 10 MiB limit." }
        require(bytes.isNotEmpty()) { "XLIFF document is empty." }
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16)
            else -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }

    fun import(xml: String, sourceLocale: String, targetLocale: String): ImportResult {
        require(xml.length <= MAX_BYTES) { "XLIFF document exceeds the 10 MiB limit." }
        require(validPair(sourceLocale, targetLocale)) { "A valid, different locale pair is required." }
        require(!DOCTYPE_REGEX.containsMatchIn(xml)) { "DOCTYPE declarations are not accepted in XLIFF files." }
        val from = canonical(sourceLocale)
        val to = canonical(targetLocale)
        val parser = KXmlParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(xml))
        }
        var event = parser.eventType
        while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) event = parser.nextToken()
        require(event == XmlPullParser.START_TAG && parser.name == "xliff") { "The document root must be <xliff>." }
        require(parser.getAttributeValue(null, "version") == "1.2") {
            "Only XLIFF version 1.2 is supported by this adapter."
        }
        require(parser.namespace.isNullOrEmpty() || parser.namespace == XLIFF_NS) { "Unexpected XLIFF namespace." }

        val result = mutableListOf<TranslationMemoryEngine.Segment>()
        val warnings = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        var skipped = 0
        var unitCount = 0
        while (true) {
            event = parser.nextToken()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG && parser.name == "file") {
                val fileSource = parser.getAttributeValue(null, "source-language")?.let(::canonical).orEmpty()
                val fileTarget = parser.getAttributeValue(null, "target-language")?.let(::canonical).orEmpty()
                while (true) {
                    val fe = parser.nextToken()
                    if (fe == XmlPullParser.END_TAG && parser.name == "file") break
                    if (fe == XmlPullParser.END_DOCUMENT) break
                    if (fe == XmlPullParser.START_TAG && parser.name == "body") {
                        while (true) {
                            val be = parser.nextToken()
                            if (be == XmlPullParser.END_TAG && parser.name == "body") break
                            if (be == XmlPullParser.END_DOCUMENT) break
                            if (be == XmlPullParser.START_TAG && parser.name == "trans-unit") {
                                unitCount++
                                require(unitCount <= MAX_UNITS) { "XLIFF contains more than $MAX_UNITS translation units." }
                                val unit = readUnit(parser)
                                val source = unit.source
                                val target = unit.target
                                val sourceLang = fileSource
                                val targetLang = fileTarget
                                val reason = when {
                                    !unit.translate -> "translate=no"
                                    sourceLang != from || targetLang != to -> "file locale pair does not match selected pair"
                                    source == null || target == null -> "source or target is missing"
                                    source.inline || target.inline -> "inline XLIFF codes are not supported by this plain-text adapter"
                                    source.text.isBlank() || target.text.isBlank() -> "source or target is empty"
                                    else -> null
                                }
                                if (reason != null) {
                                    skipped++
                                    if (warnings.size < MAX_WARNINGS) warnings += "Unit $unitCount skipped: $reason."
                                } else {
                                    val s = source!!
                                    val t = target!!
                                    val p = unit.properties
                                    result += TranslationMemoryEngine.Segment(
                                        id = stableId(unit.id, s.text, t.text, unitCount, ids),
                                        sourceLocale = from, targetLocale = to,
                                        sourceText = s.text, targetText = t.text,
                                        resourceId = p[PROP_RESOURCE_ID].orEmpty().ifBlank { unit.resourceName },
                                        contextKey = p[PROP_CONTEXT_KEY].orEmpty(),
                                        resourceKind = p[PROP_RESOURCE_KIND].orEmpty().ifBlank { unit.resourceKind.ifBlank { "STRING" } },
                                        placeholderSignature = p[PROP_PLACEHOLDER].orEmpty(),
                                        markupSignature = p[PROP_MARKUP].orEmpty(),
                                        glossaryVersion = p[PROP_GLOSSARY]?.toIntOrNull()?.takeIf { it > 0 },
                                        status = TranslationMemoryEngine.Status.DRAFT,
                                        provenance = "XLIFF_1_2_IMPORT:" + p[PROP_PROVENANCE].orEmpty(),
                                        updatedAtEpochMillis = p[PROP_UPDATED]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                                    )
                                }
                            } else if (be == XmlPullParser.START_TAG) {
                                // Groups are common in XLIFF; skip rather than accidentally losing hierarchy.
                                skipElement(parser)
                                skipped++
                                if (warnings.size < MAX_WARNINGS) warnings += "Grouped or unsupported body element skipped."
                            }
                        }
                    } else if (fe == XmlPullParser.START_TAG) skipElement(parser)
                }
            }
        }
        return ImportResult(result, skipped, warnings)
    }

    fun export(segments: List<TranslationMemoryEngine.Segment>, sourceLocale: String, targetLocale: String): String {
        require(validPair(sourceLocale, targetLocale)) { "A valid, different locale pair is required." }
        val from = canonical(sourceLocale)
        val to = canonical(targetLocale)
        val eligible = segments.filter {
            canonical(it.sourceLocale) == from && canonical(it.targetLocale) == to &&
                it.status == TranslationMemoryEngine.Status.APPROVED &&
                it.sourceText.isNotBlank() && it.targetText.isNotBlank()
        }.sortedWith(compareBy<TranslationMemoryEngine.Segment>({ it.id }, { it.sourceText }))
        val out = StringWriter()
        val x = KXmlSerializer().apply {
            setOutput(out)
            setPrefix("", XLIFF_NS)
            startDocument("UTF-8", true)
            startTag(XLIFF_NS, "xliff").attribute("", "version", "1.2")
            startTag(XLIFF_NS, "file")
                .attribute("", "original", "revanss-translation-memory")
                .attribute("", "source-language", from)
                .attribute("", "target-language", to)
                .attribute("", "datatype", "plaintext")
            startTag(XLIFF_NS, "body")
            eligible.forEach { s ->
                startTag(XLIFF_NS, "trans-unit")
                    .attribute("", "id", exportId(s.id))
                    .attribute("", "approved", "no")
                    .attribute("", "translate", "yes")
                if (s.resourceId.isNotBlank()) attribute("", "resname", s.resourceId)
                if (s.resourceKind.isNotBlank()) attribute("", "restype", s.resourceKind)
                startTag(XLIFF_NS, "source").attribute(XML_NS, "space", "preserve").text(s.sourceText)
                endTag(XLIFF_NS, "source")
                startTag(XLIFF_NS, "target").attribute(XML_NS, "space", "preserve").text(s.targetText)
                endTag(XLIFF_NS, "target")
                val props = listOf(
                    PROP_RESOURCE_ID to s.resourceId, PROP_CONTEXT_KEY to s.contextKey,
                    PROP_RESOURCE_KIND to s.resourceKind, PROP_PLACEHOLDER to s.placeholderSignature,
                    PROP_MARKUP to s.markupSignature, PROP_GLOSSARY to s.glossaryVersion?.toString().orEmpty(),
                    PROP_PROVENANCE to s.provenance, PROP_UPDATED to s.updatedAtEpochMillis.toString()
                ).filter { it.second.isNotEmpty() }
                if (props.isNotEmpty()) {
                    startTag(XLIFF_NS, "prop-group").attribute("", "name", "x-revanss")
                    props.forEach { (type, value) ->
                        startTag(XLIFF_NS, "prop").attribute("", "prop-type", type).text(value)
                        endTag(XLIFF_NS, "prop")
                    }
                    endTag(XLIFF_NS, "prop-group")
                }
                endTag(XLIFF_NS, "trans-unit")
            }
            endTag(XLIFF_NS, "body")
            endTag(XLIFF_NS, "file")
            endTag(XLIFF_NS, "xliff")
            endDocument()
            flush()
        }
        return out.toString()
    }

    private fun readUnit(parser: KXmlParser): UnitData {
        val id = parser.getAttributeValue(null, "id").orEmpty()
        val name = parser.getAttributeValue(null, "resname").orEmpty()
        val kind = parser.getAttributeValue(null, "restype").orEmpty()
        val translate = !parser.getAttributeValue(null, "translate").equals("no", true)
        var source: TextValue? = null
        var target: TextValue? = null
        val props = linkedMapOf<String, String>()
        while (true) {
            val e = parser.nextToken()
            if (e == XmlPullParser.END_TAG && parser.name == "trans-unit") break
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "source" -> {
                    val v = readText(parser, "source")
                    source = if (source == null) v else TextValue(source!!.text, true)
                }
                "target" -> {
                    val v = readText(parser, "target")
                    target = if (target == null) v else TextValue(target!!.text, true)
                }
                "prop-group" -> readProps(parser, props)
                else -> skipElement(parser)
            }
        }
        return UnitData(id, name, kind, translate, source, target, props)
    }

    private fun readProps(parser: KXmlParser, props: MutableMap<String, String>) {
        while (true) {
            val e = parser.nextToken()
            if (e == XmlPullParser.END_TAG && parser.name == "prop-group") return
            if (e == XmlPullParser.END_DOCUMENT) return
            if (e == XmlPullParser.START_TAG && parser.name == "prop") {
                val type = parser.getAttributeValue(null, "prop-type")
                    ?: parser.getAttributeValue(null, "type").orEmpty()
                val value = readText(parser, "prop")
                if (type.startsWith("x-revanss-")) props[type] = value.text
            } else if (e == XmlPullParser.START_TAG) skipElement(parser)
        }
    }

    private fun readText(parser: KXmlParser, end: String): TextValue {
        val text = StringBuilder()
        var inline = false
        while (true) {
            when (parser.nextToken()) {
                XmlPullParser.END_TAG -> if (parser.name == end) return TextValue(text.toString(), inline)
                XmlPullParser.END_DOCUMENT -> return TextValue(text.toString(), inline)
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> parser.text?.let(text::append)
                XmlPullParser.START_TAG -> { inline = true; skipElement(parser) }
            }
            require(text.length <= MAX_TEXT_CHARS) { "XLIFF segment exceeds the text size limit." }
        }
    }

    private fun skipElement(parser: KXmlParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.nextToken()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun stableId(raw: String, source: String, target: String, index: Int, used: MutableSet<String>): String {
        val safe = raw.takeIf { it.matches(Regex("[A-Za-z0-9._:-]{1,120}")) }
        val base = safe?.let { if (it.startsWith("xliff-")) it else "xliff-$it" }
            ?: "xliff-" + digest("$index\u0000$source\u0000$target").take(32)
        if (used.add(base)) return base
        val unique = "$base-" + digest("$index\u0000$source\u0000$target").take(10)
        used.add(unique)
        return unique
    }

    private fun exportId(value: String): String =
        value.takeIf { it.matches(Regex("[A-Za-z0-9._:-]{1,120}")) } ?: "segment-" + digest(value).take(32)
    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    private fun canonical(value: String): String = Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()
    private fun validPair(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val x = canonical(a); val y = canonical(b)
        return x != "und" && y != "und" && x != y
    }

    private const val XLIFF_NS = "urn:oasis:names:tc:xliff:document:1.2"
    private const val XML_NS = "http://www.w3.org/XML/1998/namespace"
    private const val MAX_BYTES = 10 * 1024 * 1024
    private const val MAX_UNITS = 100_000
    private const val MAX_TEXT_CHARS = 100_000
    private const val MAX_WARNINGS = 100
    private const val PROP_RESOURCE_ID = "x-revanss-resource-id"
    private const val PROP_CONTEXT_KEY = "x-revanss-context-key"
    private const val PROP_RESOURCE_KIND = "x-revanss-resource-kind"
    private const val PROP_PLACEHOLDER = "x-revanss-placeholder-signature"
    private const val PROP_MARKUP = "x-revanss-markup-signature"
    private const val PROP_GLOSSARY = "x-revanss-glossary-version"
    private const val PROP_PROVENANCE = "x-revanss-provenance"
    private const val PROP_UPDATED = "x-revanss-updated-at"
    private val DOCTYPE_REGEX = Regex("<!\\s*DOCTYPE", RegexOption.IGNORE_CASE)
}
