package com.revanss.app.analysis

import org.kxml2.io.KXmlParser
import org.kxml2.io.KXmlSerializer
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.io.StringWriter
import java.security.MessageDigest
import java.util.Locale

/** XLIFF 2.0/2.1 plain-text adapter. Inline-code segments are skipped, never flattened. */
object Xliff2Codec {
    data class ImportResult(val segments: List<TranslationMemoryEngine.Segment>, val skippedUnits: Int, val warnings: List<String>)
    private data class Part(val text: String, val inline: Boolean)
    private data class PairText(val source: Part?, val target: Part?)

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
        require(!DOCTYPE.containsMatchIn(xml)) { "DOCTYPE declarations are not accepted." }
        val from = canonical(sourceLocale)
        val to = canonical(targetLocale)
        val p = KXmlParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(xml))
        }
        var e = p.eventType
        while (e != XmlPullParser.START_TAG && e != XmlPullParser.END_DOCUMENT) e = p.nextToken()
        require(e == XmlPullParser.START_TAG && p.name == "xliff" && p.namespace == NS) { "Invalid XLIFF 2.x root." }
        val version = p.getAttributeValue(null, "version")
        require(version == "2.0" || version == "2.1") { "Only XLIFF versions 2.0 and 2.1 are supported." }
        require(canonical(p.getAttributeValue(null, "srcLang").orEmpty()) == from &&
            canonical(p.getAttributeValue(null, "trgLang").orEmpty()) == to) {
            "XLIFF root locale pair does not match the selected pair."
        }
        val out = mutableListOf<TranslationMemoryEngine.Segment>()
        val warnings = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        val counts = intArrayOf(0, 0)
        while (true) {
            e = p.nextToken()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.START_TAG && p.namespace == NS && p.name == "file") {
                readContainer(p, "file", true, emptyList(), from, to, out, warnings, ids, counts, version)
            } else if (e == XmlPullParser.START_TAG) skip(p)
        }
        return ImportResult(out, counts[1], warnings)
    }

    private fun readContainer(
        p: KXmlParser, end: String, inherited: Boolean, path: List<String>, from: String, to: String,
        out: MutableList<TranslationMemoryEngine.Segment>, warnings: MutableList<String>,
        ids: MutableSet<String>, counts: IntArray, version: String
    ) {
        val translate = inherited && !p.getAttributeValue(null, "translate").equals("no", true)
        val nextPath = if (p.name == "group") path + (p.getAttributeValue(null, "name")
            ?: p.getAttributeValue(null, "id").orEmpty()) else path
        while (true) {
            when (p.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.END_TAG -> if (p.name == end && p.namespace == NS) return
                XmlPullParser.START_TAG -> {
                    if (p.namespace != NS) { skip(p); continue }
                    when (p.name) {
                        "group" -> readContainer(p, "group", translate, nextPath, from, to, out, warnings, ids, counts, version)
                        "unit" -> {
                            counts[0]++
                            require(counts[0] <= MAX_UNITS) { "XLIFF exceeds the 100,000 unit limit." }
                            readUnit(p, translate, nextPath, from, to, out, warnings, ids, counts, version)
                        }
                        else -> skip(p)
                    }
                }
            }
        }
    }

    private fun readUnit(
        p: KXmlParser, inherited: Boolean, path: List<String>, from: String, to: String,
        out: MutableList<TranslationMemoryEngine.Segment>, warnings: MutableList<String>,
        ids: MutableSet<String>, counts: IntArray, version: String
    ) {
        val unitId = p.getAttributeValue(null, "id").orEmpty()
        val resourceName = p.getAttributeValue(null, "name").orEmpty()
        val translate = inherited && !p.getAttributeValue(null, "translate").equals("no", true)
        val pairs = mutableListOf<PairText>()
        while (true) {
            when (p.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.END_TAG -> if (p.name == "unit" && p.namespace == NS) break
                XmlPullParser.START_TAG -> if (p.namespace == NS && p.name == "segment") pairs += readSegment(p) else skip(p)
            }
        }
        if (!translate || pairs.isEmpty()) {
            counts[1] += pairs.size.coerceAtLeast(1)
            warn(warnings, "Unit " + unitId + " skipped: " + if (!translate) "translate=no." else "no segment.")
            return
        }
        pairs.forEachIndexed { i, pair ->
            val s = pair.source
            val t = pair.target
            val reason = when {
                s == null || t == null -> "source or target missing"
                s.inline || t.inline -> "inline codes are not flattened"
                s.text.isBlank() || t.text.isBlank() -> "source or target empty"
                else -> null
            }
            if (reason != null) {
                counts[1]++
                warn(warnings, "Unit " + unitId + " segment " + (i + 1) + " skipped: " + reason + ".")
            } else {
                val source = s!!
                val target = t!!
                val rawId = if (pairs.size == 1) unitId else "$unitId-$i"
                out += TranslationMemoryEngine.Segment(
                    id = uniqueId(rawId, source.text, target.text, counts[0] * 1000 + i, ids),
                    sourceLocale = from, targetLocale = to, sourceText = source.text, targetText = target.text,
                    resourceId = resourceName, contextKey = path.filter(String::isNotBlank).joinToString("/"),
                    resourceKind = "STRING", status = TranslationMemoryEngine.Status.DRAFT,
                    provenance = "XLIFF_" + version + "_IMPORT", updatedAtEpochMillis = 0L
                )
            }
        }
    }

    private fun readSegment(p: KXmlParser): PairText {
        var source: Part? = null
        var target: Part? = null
        while (true) {
            when (p.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return PairText(source, target)
                XmlPullParser.END_TAG -> if (p.name == "segment" && p.namespace == NS) return PairText(source, target)
                XmlPullParser.START_TAG -> {
                    if (p.namespace == NS && p.name == "source") {
                        val v = readText(p, "source")
                        source = if (source == null) v else Part(source!!.text, true)
                    } else if (p.namespace == NS && p.name == "target") {
                        val v = readText(p, "target")
                        target = if (target == null) v else Part(target!!.text, true)
                    } else skip(p)
                }
            }
        }
    }

    private fun readText(p: KXmlParser, end: String): Part {
        val value = StringBuilder()
        var inline = false
        while (true) {
            when (p.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return Part(value.toString(), inline)
                XmlPullParser.END_TAG -> if (p.name == end && p.namespace == NS) return Part(value.toString(), inline)
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> p.text?.let(value::append)
                XmlPullParser.START_TAG -> { inline = true; skip(p) }
            }
            require(value.length <= MAX_TEXT) { "XLIFF segment exceeds 100,000 characters." }
        }
    }

    private fun skip(p: KXmlParser) {
        var depth = 1
        while (depth > 0) when (p.nextToken()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
            XmlPullParser.END_DOCUMENT -> return
        }
    }

    fun export(segments: List<TranslationMemoryEngine.Segment>, sourceLocale: String, targetLocale: String, version: String = "2.0"): String {
        require(validPair(sourceLocale, targetLocale)) { "A valid, different locale pair is required." }
        require(version == "2.0" || version == "2.1") { "Only XLIFF versions 2.0 and 2.1 are supported." }
        val from = canonical(sourceLocale)
        val to = canonical(targetLocale)
        val eligible = segments.filter {
            canonical(it.sourceLocale) == from && canonical(it.targetLocale) == to &&
                it.status == TranslationMemoryEngine.Status.APPROVED && it.sourceText.isNotBlank() && it.targetText.isNotBlank()
        }.sortedWith(compareBy<TranslationMemoryEngine.Segment>({ it.id }, { it.sourceText }))
        val writer = StringWriter()
        KXmlSerializer().apply {
            setOutput(writer)
            setPrefix("", NS)
            startDocument("UTF-8", true)
            startTag(NS, "xliff").attribute("", "version", version).attribute("", "srcLang", from).attribute("", "trgLang", to)
            startTag(NS, "file").attribute("", "id", "revanss-file")
            eligible.forEachIndexed { i, segment ->
                startTag(NS, "unit").attribute("", "id", safeId(segment.id, i))
                if (segment.resourceId.isNotBlank()) attribute("", "name", segment.resourceId)
                startTag(NS, "segment")
                startTag(NS, "source").text(segment.sourceText); endTag(NS, "source")
                startTag(NS, "target").text(segment.targetText); endTag(NS, "target")
                endTag(NS, "segment"); endTag(NS, "unit")
            }
            endTag(NS, "file"); endTag(NS, "xliff"); endDocument(); flush()
        }
        return writer.toString()
    }

    private fun uniqueId(raw: String, source: String, target: String, index: Int, used: MutableSet<String>): String {
        val base = "xliff2-" + (raw.takeIf { it.matches(Regex("[A-Za-z0-9._:-]{1,100}")) }
            ?: digest(index.toString() + "|" + source + "|" + target).take(32))
        if (used.add(base)) return base
        val duplicate = base + "-" + digest(index.toString() + "|" + source + "|" + target).take(10)
        used.add(duplicate)
        return duplicate
    }
    private fun safeId(id: String, index: Int): String =
        id.takeIf { it.matches(Regex("[A-Za-z0-9._:-]{1,100}")) } ?: "segment-$index-" + digest(id).take(20)
    private fun digest(s: String): String = MessageDigest.getInstance("SHA-256")
        .digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun canonical(s: String): String = Locale.forLanguageTag(s.trim().replace('_', '-')).toLanguageTag()
    private fun validPair(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val x = canonical(a); val y = canonical(b)
        return x != "und" && y != "und" && x != y
    }
    private fun warn(list: MutableList<String>, text: String) { if (list.size < MAX_WARNINGS) list += text }

    private const val NS = "urn:oasis:names:tc:xliff:document:2.0"
    private const val MAX_BYTES = 10 * 1024 * 1024
    private const val MAX_UNITS = 100_000
    private const val MAX_TEXT = 100_000
    private const val MAX_WARNINGS = 100
    private val DOCTYPE = Regex("<!\\s*DOCTYPE", RegexOption.IGNORE_CASE)
}
