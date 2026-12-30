package com.revanss.app.analysis

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded reader for Android compiled binary XML. Metadata extraction only. */
class BinaryAndroidManifestParser(
    private val maxBytes: Int = 8 * 1024 * 1024,
    private val maxStringCount: Int = 200_000,
    private val maxAttributesPerElement: Int = 4_096
) {
    data class Metadata(
        val packageName: String?, val splitName: String?, val versionCode: Long?,
        val versionName: String?, val minSdk: String?, val targetSdk: String?,
        val applicationLabel: String?, val permissions: List<String>, val warnings: List<String>
    )
    class ParseException(message: String) : IllegalArgumentException(message)

    init {
        require(maxBytes > 0 && maxStringCount > 0 && maxAttributesPerElement > 0)
    }

    fun parse(bytes: ByteArray): Metadata {
        if (bytes.isEmpty() || bytes.size > maxBytes) throw ParseException("Manifest size is empty or exceeds the configured limit.")
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        requireRange(0, 8, bytes.size, "XML header")
        if (u16(buffer, 0) != RES_XML_TYPE) throw ParseException("Not an Android binary XML document.")
        val rootHeaderSize = u16(buffer, 2)
        val rootSize = u32(buffer, 4).toIntChecked("XML document size")
        if (rootHeaderSize < 8 || rootSize < rootHeaderSize || rootSize != bytes.size) throw ParseException("Invalid Android binary XML document bounds.")

        var strings: List<String>? = null
        val elements = mutableListOf<Element>()
        var offset = rootHeaderSize
        var chunkCount = 0
        while (offset < rootSize) {
            chunkCount++
            if (chunkCount > MAX_CHUNKS) throw ParseException("XML chunk count exceeds the configured limit.")
            requireRange(offset, 8, rootSize, "XML chunk header")
            val type = u16(buffer, offset)
            val headerSize = u16(buffer, offset + 2)
            val chunkSize = u32(buffer, offset + 4).toIntChecked("XML chunk size")
            if (headerSize < 8 || chunkSize < headerSize || chunkSize > rootSize - offset) throw ParseException("Invalid XML chunk bounds at offset $offset.")
            when (type) {
                RES_STRING_POOL_TYPE -> {
                    if (strings != null) throw ParseException("Multiple string pools are not supported.")
                    strings = parseStringPool(buffer, offset, headerSize, chunkSize)
                }
                RES_XML_START_ELEMENT_TYPE -> {
                    val pool = strings ?: throw ParseException("Element appears before the string pool.")
                    elements += parseStartElement(buffer, offset, headerSize, chunkSize, pool)
                }
            }
            offset += chunkSize
        }
        if (offset != rootSize) throw ParseException("XML chunks do not end at the declared document boundary.")
        val pool = strings ?: throw ParseException("Android XML string pool is missing.")
        val manifest = elements.firstOrNull { it.name == "manifest" } ?: throw ParseException("Manifest root element is missing.")
        val packageName = manifest.attributes["package"]
        val splitName = manifest.attributes["split"]
        val versionCode = manifest.attributes["versionCode"]?.toLongOrNull()
        val versionName = manifest.attributes["versionName"]
        val sdk = elements.firstOrNull { it.name == "uses-sdk" }
        val applicationLabel = elements.firstOrNull { it.name == "application" }?.attributes?.get("label")
        val permissions = elements.filter { it.name == "uses-permission" || it.name == "uses-permission-sdk-23" }
            .mapNotNull { it.attributes["name"] }.distinct()
        val warnings = buildList {
            if (packageName.isNullOrBlank()) add("Manifest package name is missing.")
            if (versionCode == null) add("Manifest versionCode is missing or is not a numeric literal.")
            if (applicationLabel?.startsWith("@") == true) add("Application label is a resource reference; resources.arsc resolution is required.")
            if (pool.isEmpty()) add("Manifest string pool is empty.")
        }
        return Metadata(packageName, splitName, versionCode, versionName,
            sdk?.attributes?.get("minSdkVersion"), sdk?.attributes?.get("targetSdkVersion"),
            applicationLabel, permissions, warnings)
    }

    private data class Element(val name: String, val attributes: Map<String, String>)

    private fun parseStartElement(buffer: ByteBuffer, offset: Int, headerSize: Int, chunkSize: Int, strings: List<String>): Element {
        if (headerSize < 16 || chunkSize < 36) throw ParseException("Start-element chunk is too small.")
        val ext = offset + 16
        requireRange(ext, 20, offset + chunkSize, "Start-element extension")
        val name = stringAt(strings, u32(buffer, ext + 4).toIntChecked("Element name index"), "element name")
        val attributeStart = u16(buffer, ext + 8)
        val attributeSize = u16(buffer, ext + 10)
        val count = u16(buffer, ext + 12)
        if (count > maxAttributesPerElement) throw ParseException("Element attribute count exceeds the configured limit.")
        if (attributeStart < 20) throw ParseException("Invalid binary XML attribute offset.")
        if (attributeSize < 20) throw ParseException("Unsupported binary XML attribute size.")
        val attrsOffset = ext + attributeStart
        val bytes = count.toLong() * attributeSize.toLong()
        if (bytes > Int.MAX_VALUE) throw ParseException("Attribute block is too large.")
        requireRange(attrsOffset, bytes.toInt(), offset + chunkSize, "Attribute block")
        val attrs = linkedMapOf<String, String>()
        repeat(count) { index ->
            val pos = attrsOffset + index * attributeSize
            val attrName = stringAt(strings, u32(buffer, pos + 4).toIntChecked("Attribute name index"), "attribute name")
            val raw = u32(buffer, pos + 8)
            val type = u8(buffer, pos + 15)
            val data = u32(buffer, pos + 16)
            attrs[attrName] = if (raw != NO_INDEX) stringAt(strings, raw.toIntChecked("Raw value index"), "raw attribute value")
                else decodeTypedValue(type, data, strings)
        }
        return Element(name, attrs)
    }

    private fun decodeTypedValue(type: Int, data: Long, strings: List<String>): String = when (type) {
        TYPE_STRING -> stringAt(strings, data.toIntChecked("Typed string index"), "typed string value")
        TYPE_REFERENCE -> "@0x" + data.toString(16).padStart(8, '0')
        TYPE_ATTRIBUTE -> "?0x" + data.toString(16).padStart(8, '0')
        TYPE_INT_DEC -> data.toInt().toString()
        TYPE_INT_HEX -> "0x" + data.toString(16)
        TYPE_INT_BOOLEAN -> if (data != 0L) "true" else "false"
        TYPE_NULL -> ""
        else -> "typed(0x\${type.toString(16)}:0x\${data.toString(16)})"
    }

    private fun parseStringPool(buffer: ByteBuffer, offset: Int, headerSize: Int, chunkSize: Int): List<String> {
        if (headerSize < 28) throw ParseException("Invalid string-pool header.")
        val stringCount = u32(buffer, offset + 8).toIntChecked("String count")
        val styleCount = u32(buffer, offset + 12).toIntChecked("Style count")
        val flags = u32(buffer, offset + 16)
        val stringsStart = u32(buffer, offset + 20).toIntChecked("String data offset")
        val stylesStart = u32(buffer, offset + 24).toIntChecked("Style data offset")
        if (stringCount > maxStringCount || styleCount > maxStringCount) throw ParseException("String pool exceeds the configured count limit.")
        val offsetsStart = offset + headerSize
        val offsetsBytes = (stringCount.toLong() + styleCount.toLong()) * 4L
        if (offsetsBytes > Int.MAX_VALUE) throw ParseException("String-pool offsets are too large.")
        requireRange(offsetsStart, offsetsBytes.toInt(), offset + chunkSize, "String-pool offsets")
        val dataStart = offset + stringsStart
        val dataEnd = if (stylesStart == 0) offset + chunkSize else offset + stylesStart
        val minimumStringDataOffset = headerSize.toLong() + offsetsBytes
        if (stringsStart.toLong() < minimumStringDataOffset || dataStart > dataEnd || dataEnd > offset + chunkSize || (stylesStart != 0 && stylesStart < stringsStart)) throw ParseException("Invalid string-pool data bounds.")
        val utf8 = (flags and UTF8_FLAG.toLong()) != 0L
        return List(stringCount) { index ->
            val relative = u32(buffer, offsetsStart + index * 4).toIntChecked("String offset")
            val position = dataStart + relative
            if (position < dataStart || position >= dataEnd) throw ParseException("String offset is outside the string-pool data.")
            if (utf8) decodeUtf8String(buffer, position, dataEnd) else decodeUtf16String(buffer, position, dataEnd)
        }
    }

    private fun decodeUtf8String(buffer: ByteBuffer, start: Int, end: Int): String {
        val (utf16Length, afterChars) = readLength8(buffer, start, end)
        val (length, position) = readLength8(buffer, afterChars, end)
        if (length < 0 || length > end - position - 1) throw ParseException("UTF-8 string exceeds string-pool bounds.")
        val bytes = ByteArray(length) { buffer.get(position + it) }
        if (buffer.get(position + length).toInt() != 0) throw ParseException("UTF-8 string is not null-terminated.")
        val decoded = bytes.toString(Charsets.UTF_8)
        if (decoded.length != utf16Length) throw ParseException("UTF-8 string character length does not match its header.")
        return decoded
    }

    private fun decodeUtf16String(buffer: ByteBuffer, start: Int, end: Int): String {
        val (length, position) = readLength16(buffer, start, end)
        val byteLength = length.toLong() * 2L
        if (byteLength > end - position - 2L) throw ParseException("UTF-16 string exceeds string-pool bounds.")
        val chars = CharArray(length) { index -> u16(buffer, position + index * 2).toChar() }
        if (u16(buffer, position + length * 2) != 0) throw ParseException("UTF-16 string is not null-terminated.")
        return String(chars)
    }

    private fun readLength8(buffer: ByteBuffer, pos: Int, end: Int): Pair<Int, Int> {
        requireRange(pos, 1, end, "UTF-8 string length")
        val first = u8(buffer, pos)
        return if ((first and 0x80) == 0) first to pos + 1 else {
            requireRange(pos, 2, end, "UTF-8 extended string length")
            (((first and 0x7f) shl 8) or u8(buffer, pos + 1)) to pos + 2
        }
    }

    private fun readLength16(buffer: ByteBuffer, pos: Int, end: Int): Pair<Int, Int> {
        requireRange(pos, 2, end, "UTF-16 string length")
        val first = u16(buffer, pos)
        return if ((first and 0x8000) == 0) first to pos + 2 else {
            requireRange(pos, 4, end, "UTF-16 extended string length")
            (((first and 0x7fff) shl 16) or u16(buffer, pos + 2)) to pos + 4
        }
    }

    private fun stringAt(strings: List<String>, index: Int, description: String): String {
        if (index !in strings.indices) throw ParseException("Invalid $description index.")
        return strings[index]
    }
    private fun requireRange(start: Int, length: Int, limit: Int, description: String) {
        if (start < 0 || length < 0 || start > limit || length > limit - start) throw ParseException("$description is outside the input bounds.")
    }
    private fun u8(buffer: ByteBuffer, offset: Int) = buffer.get(offset).toInt() and 0xff
    private fun u16(buffer: ByteBuffer, offset: Int) = buffer.getShort(offset).toInt() and 0xffff
    private fun u32(buffer: ByteBuffer, offset: Int) = buffer.getInt(offset).toLong() and 0xffff_ffffL
    private fun Long.toIntChecked(description: String): Int {
        if (this > Int.MAX_VALUE.toLong()) throw ParseException("$description is too large.")
        return toInt()
    }

    private companion object {
        const val MAX_CHUNKS = 100_000
        const val RES_XML_TYPE = 0x0003
        const val RES_STRING_POOL_TYPE = 0x0001
        const val RES_XML_START_ELEMENT_TYPE = 0x0102
        const val UTF8_FLAG = 0x00000100
        const val NO_INDEX = 0xffff_ffffL
        const val TYPE_NULL = 0x00
        const val TYPE_REFERENCE = 0x01
        const val TYPE_ATTRIBUTE = 0x02
        const val TYPE_STRING = 0x03
        const val TYPE_INT_DEC = 0x10
        const val TYPE_INT_HEX = 0x11
        const val TYPE_INT_BOOLEAN = 0x12
    }
}
