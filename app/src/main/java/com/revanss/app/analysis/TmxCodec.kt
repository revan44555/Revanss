package com.revanss.app.analysis

import java.io.StringReader
import java.io.StringWriter
import java.security.MessageDigest
import java.util.Locale

/**
 * Conservative TMX 1.4b Level 1 codec.
 *
 * Plain-text segments are imported. Translation units containing inline TMX markup are
 * skipped rather than flattening codes and creating unsafe matches. Imported segments are
 * always DRAFT, irrespective of metadata in the incoming file.
 */
object TmxCodec {
    data class ImportResult(
        val segments: List<TranslationMemoryEngine.Segment>,
        val skippedUnits: Int,
        val warnings: List<String>
    )

    private data class Variant(val locale: String, val text: String, val hasInlineMarkup: Boolean)
    private data class UnitData(
        val tuid: String,
        val variants: List<Variant>,
        val properties: Map<String, String>,
        val hasDuplicateLocale: Boolean
    )

    fun decode(bytes: ByteArray): String {
        require(bytes.size <= MAX_DOCUMENT_BYTES) { "TMX document exceeds the 10 MiB limit." }
        require(bytes.isNotEmpty()) { "TMX document is empty." }
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, Charsets.UTF_16)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, Charsets.UTF_16)
            else -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }

    fun import(
        xml: String,
        sourceLocale: String,
        targetLocale: String
    ): ImportResult {
        require(xml.length <= MAX_DOCUMENT_BYTES) { "TMX document exceeds the 10 MiB limit." }
        require(validLocalePair(sourceLocale, targetLocale)) { "A valid, different locale pair is required." }
        require(!DOCTYPE_REGEX.containsMatchIn(xml)) { "DOCTYPE declarations are not accepted in TMX files." }

        val sourceTag = canonicalLocale(sourceLocale)
        val targetTag = canonicalLocale(targetLocale)
        // DTD declarations are rejected above. Keep parser defaults to avoid
        // optional feature-toggle differences across Android/JVM SafeXmlPullParser builds.
        val parser = SafeXmlPullParser().apply {
            setInput(StringReader(xml))
        }

        var event = parser.eventType
        while (event != SafeXmlPullParser.START_TAG && event != SafeXmlPullParser.END_DOCUMENT) {
            event = parser.nextToken()
        }
        require(event == SafeXmlPullParser.START_TAG && parser.name == "tmx") {
            "The document root must be <tmx>."
        }
        require(parser.getAttributeValue(null, "version")?.startsWith("1.4") == true) {
            "Only TMX version 1.4/1.4b is supported."
        }

        val imported = mutableListOf<TranslationMemoryEngine.Segment>()
        val warnings = mutableListOf<String>()
        val usedIds = mutableSetOf<String>()
        var skipped = 0
        var unitIndex = 0

        while (true) {
            event = parser.nextToken()
            if (event == SafeXmlPullParser.END_DOCUMENT) break
            if (event == SafeXmlPullParser.START_TAG && parser.name == "body") {
                while (true) {
                    val bodyEvent = parser.nextToken()
                    if (bodyEvent == SafeXmlPullParser.END_TAG && parser.name == "body") break
                    if (bodyEvent == SafeXmlPullParser.END_DOCUMENT) break
                    if (bodyEvent == SafeXmlPullParser.START_TAG && parser.name == "tu") {
                        unitIndex += 1
                        require(unitIndex <= MAX_TRANSLATION_UNITS) {
                            "TMX contains more than $MAX_TRANSLATION_UNITS translation units."
                        }
                        val unit = readUnit(parser)
                        val sourceVariants = unit.variants.filter { it.locale == sourceTag }
                        val targetVariants = unit.variants.filter { it.locale == targetTag }
                        when {
                            unit.hasDuplicateLocale -> {
                                skipped++
                                addWarning(warnings, "Unit $unitIndex skipped: duplicate language variant.")
                            }
                            sourceVariants.size != 1 || targetVariants.size != 1 -> {
                                skipped++
                                addWarning(warnings, "Unit $unitIndex skipped: selected source/target pair is missing.")
                            }
                            sourceVariants.single().hasInlineMarkup || targetVariants.single().hasInlineMarkup -> {
                                skipped++
                                addWarning(warnings, "Unit $unitIndex skipped: inline TMX markup is not supported by this Level 1 importer.")
                            }
                            sourceVariants.single().text.isBlank() || targetVariants.single().text.isBlank() -> {
                                skipped++
                                addWarning(warnings, "Unit $unitIndex skipped: source or target text is empty.")
                            }
                            else -> {
                                val source = sourceVariants.single().text
                                val target = targetVariants.single().text
                                val id = stableId(unit.tuid, source, target, unitIndex, usedIds)
                                val props = unit.properties
                                imported += TranslationMemoryEngine.Segment(
                                    id = id,
                                    sourceLocale = sourceTag,
                                    targetLocale = targetTag,
                                    sourceText = source,
                                    targetText = target,
                                    resourceId = props[PROP_RESOURCE_ID].orEmpty(),
                                    contextKey = props[PROP_CONTEXT_KEY].orEmpty(),
                                    resourceKind = props[PROP_RESOURCE_KIND]?.takeIf { it.isNotBlank() } ?: "STRING",
                                    placeholderSignature = props[PROP_PLACEHOLDER].orEmpty(),
                                    markupSignature = props[PROP_MARKUP].orEmpty(),
                                    glossaryVersion = props[PROP_GLOSSARY_VERSION]?.toIntOrNull()?.takeIf { it > 0 },
                                    status = TranslationMemoryEngine.Status.DRAFT,
                                    provenance = "TMX_IMPORT:" + props[PROP_PROVENANCE].orEmpty(),
                                    updatedAtEpochMillis = props[PROP_UPDATED_AT]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                                )
                            }
                        }
                    } else if (bodyEvent == SafeXmlPullParser.START_TAG) {
                        skipElement(parser)
                    }
                }
            }
        }
        return ImportResult(imported, skipped, warnings)
    }

    fun export(
        segments: List<TranslationMemoryEngine.Segment>,
        sourceLocale: String,
        targetLocale: String
    ): String {
        require(validLocalePair(sourceLocale, targetLocale)) { "A valid, different locale pair is required." }
        val sourceTag = canonicalLocale(sourceLocale)
        val targetTag = canonicalLocale(targetLocale)
        val eligible = segments.filter {
            canonicalLocale(it.sourceLocale) == sourceTag &&
                canonicalLocale(it.targetLocale) == targetTag &&
                it.status == TranslationMemoryEngine.Status.APPROVED &&
                it.sourceText.isNotBlank() && it.targetText.isNotBlank()
        }.sortedWith(compareBy<TranslationMemoryEngine.Segment>({ it.id }, { it.sourceText }))

        val writer = StringWriter()
        val serializer = SafeXmlSerializer().apply {
            setOutput(writer)
            setPrefix("xml", XML_NAMESPACE)
            startDocument("UTF-8", true)
            startTag("", "tmx").attribute("", "version", "1.4")
            startTag("", "header")
                .attribute("", "creationtool", "Revanss")
                .attribute("", "creationtoolversion", "0.1.0")
                .attribute("", "segtype", "sentence")
                .attribute("", "adminlang", sourceTag)
                .attribute("", "srclang", sourceTag)
                .attribute("", "datatype", "plaintext")
                .attribute("", "o-tmf", "Revanss")
            endTag("", "header")
            startTag("", "body")
            eligible.forEach { segment ->
                startTag("", "tu").attribute("", "tuid", segment.id)
                writeProperty(this, PROP_RESOURCE_ID, segment.resourceId)
                writeProperty(this, PROP_CONTEXT_KEY, segment.contextKey)
                writeProperty(this, PROP_RESOURCE_KIND, segment.resourceKind)
                writeProperty(this, PROP_PLACEHOLDER, segment.placeholderSignature)
                writeProperty(this, PROP_MARKUP, segment.markupSignature)
                writeProperty(this, PROP_GLOSSARY_VERSION, segment.glossaryVersion?.toString().orEmpty())
                writeProperty(this, PROP_PROVENANCE, segment.provenance)
                writeProperty(this, PROP_UPDATED_AT, segment.updatedAtEpochMillis.toString())

                startTag("", "tuv").attribute(XML_NAMESPACE, "lang", sourceTag)
                startTag("", "seg").text(segment.sourceText).endTag("", "seg")
                endTag("", "tuv")
                startTag("", "tuv").attribute(XML_NAMESPACE, "lang", targetTag)
                startTag("", "seg").text(segment.targetText).endTag("", "seg")
                endTag("", "tuv")
                endTag("", "tu")
            }
            endTag("", "body")
            endTag("", "tmx")
            endDocument()
            flush()
        }
        return writer.toString()
    }

    private fun readUnit(parser: SafeXmlPullParser): UnitData {
        val tuid = parser.getAttributeValue(null, "tuid").orEmpty()
        val variants = mutableListOf<Variant>()
        val properties = linkedMapOf<String, String>()
        val seenLocales = mutableSetOf<String>()
        var duplicate = false

        while (true) {
            val event = parser.nextToken()
            if (event == SafeXmlPullParser.END_TAG && parser.name == "tu") break
            if (event == SafeXmlPullParser.END_DOCUMENT) break
            if (event != SafeXmlPullParser.START_TAG) continue
            when (parser.name) {
                "tuv" -> {
                    val variant = readVariant(parser)
                    if (variant.locale.isNotBlank() && !seenLocales.add(variant.locale)) duplicate = true
                    variants += variant
                }
                "prop" -> {
                    val type = parser.getAttributeValue(null, "type").orEmpty()
                    val value = readSimpleText(parser)
                    if (type.startsWith("x-revanss-")) properties[type] = value
                }
                else -> skipElement(parser)
            }
        }
        return UnitData(tuid, variants, properties, duplicate)
    }

    private fun readVariant(parser: SafeXmlPullParser): Variant {
        val rawLocale = parser.getAttributeValue(null, "xml:lang")
            ?: parser.getAttributeValue(XML_NAMESPACE, "lang")
            ?: parser.getAttributeValue(null, "lang")
        val locale = rawLocale?.let(::canonicalLocale).orEmpty()
        var text = ""
        var hasInline = false
        while (true) {
            val event = parser.nextToken()
            if (event == SafeXmlPullParser.END_TAG && parser.name == "tuv") break
            if (event == SafeXmlPullParser.END_DOCUMENT) break
            if (event != SafeXmlPullParser.START_TAG) continue
            if (parser.name == "seg") {
                val parsed = readSegmentText(parser)
                if (text.isNotEmpty()) hasInline = true
                text = parsed.first
                hasInline = hasInline || parsed.second
            } else {
                skipElement(parser)
            }
        }
        return Variant(locale, text, hasInline)
    }

    private fun readSegmentText(parser: SafeXmlPullParser): Pair<String, Boolean> {
        val result = StringBuilder()
        var inline = false
        while (true) {
            when (val event = parser.nextToken()) {
                SafeXmlPullParser.END_TAG -> if (parser.name == "seg") return result.toString() to inline
                SafeXmlPullParser.END_DOCUMENT -> return result.toString() to inline
                SafeXmlPullParser.TEXT, SafeXmlPullParser.CDSECT, SafeXmlPullParser.ENTITY_REF ->
                    parser.text?.let(result::append)
                SafeXmlPullParser.START_TAG -> {
                    inline = true
                    skipElement(parser)
                }
            }
            require(result.length <= MAX_SEGMENT_CHARS) { "TMX segment exceeds the text size limit." }
        }
    }

    private fun readSimpleText(parser: SafeXmlPullParser): String {
        val result = StringBuilder()
        while (true) {
            when (parser.nextToken()) {
                SafeXmlPullParser.END_TAG -> if (parser.name == "prop") return result.toString()
                SafeXmlPullParser.END_DOCUMENT -> return result.toString()
                SafeXmlPullParser.TEXT, SafeXmlPullParser.CDSECT, SafeXmlPullParser.ENTITY_REF ->
                    parser.text?.let(result::append)
                SafeXmlPullParser.START_TAG -> skipElement(parser)
            }
            require(result.length <= MAX_PROPERTY_CHARS) { "TMX property exceeds the text size limit." }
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

    private fun writeProperty(serializer: SafeXmlSerializer, type: String, value: String) {
        if (value.isEmpty()) return
        serializer.startTag("", "prop").attribute("", "type", type).text(value).endTag("", "prop")
    }

    private fun stableId(
        tuid: String,
        source: String,
        target: String,
        index: Int,
        used: MutableSet<String>
    ): String {
        val base = if (tuid.matches(Regex("[A-Za-z0-9._:-]{1,120}"))) {
            if (tuid.startsWith("tmx-")) tuid else "tmx-$tuid"
        } else {
            "tmx-" + digest("$index\u0000$source\u0000$target").take(32)
        }
        if (used.add(base)) return base
        val unique = "$base-" + digest("$index\u0000$source\u0000$target").take(10)
        used.add(unique)
        return unique
    }

    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    private fun validLocalePair(source: String, target: String): Boolean {
        if (source.isBlank() || target.isBlank()) return false
        val sourceTag = canonicalLocale(source)
        val targetTag = canonicalLocale(target)
        return sourceTag != "und" && targetTag != "und" && sourceTag != targetTag
    }

    private fun addWarning(warnings: MutableList<String>, warning: String) {
        if (warnings.size < MAX_WARNINGS) warnings += warning
    }

    private const val XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace"
    private const val MAX_DOCUMENT_BYTES = 10 * 1024 * 1024
    private const val MAX_TRANSLATION_UNITS = 100_000
    private const val MAX_SEGMENT_CHARS = 100_000
    private const val MAX_PROPERTY_CHARS = 16_384
    private const val MAX_WARNINGS = 100
    private const val PROP_RESOURCE_ID = "x-revanss-resource-id"
    private const val PROP_CONTEXT_KEY = "x-revanss-context-key"
    private const val PROP_RESOURCE_KIND = "x-revanss-resource-kind"
    private const val PROP_PLACEHOLDER = "x-revanss-placeholder-signature"
    private const val PROP_MARKUP = "x-revanss-markup-signature"
    private const val PROP_GLOSSARY_VERSION = "x-revanss-glossary-version"
    private const val PROP_PROVENANCE = "x-revanss-provenance"
    private const val PROP_UPDATED_AT = "x-revanss-updated-at"
    private val DOCTYPE_REGEX = Regex("<!\\s*DOCTYPE", RegexOption.IGNORE_CASE)
}
