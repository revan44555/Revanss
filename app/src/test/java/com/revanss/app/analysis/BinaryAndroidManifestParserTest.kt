package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class BinaryAndroidManifestParserTest {
    @Test fun extractsMetadataAndPermissions() {
        val result = BinaryAndroidManifestParser().parse(manifestFixture())
        assertEquals("com.example.game", result.packageName)
        assertEquals("demo", result.splitName)
        assertEquals(42L, result.versionCode)
        assertEquals("1.2.3", result.versionName)
        assertEquals("23", result.minSdk)
        assertEquals("35", result.targetSdk)
        assertEquals("Example Game", result.applicationLabel)
        assertEquals(listOf("android.permission.INTERNET"), result.permissions)
    }

    @Test fun parsesUtf16StringPool() {
        val result = BinaryAndroidManifestParser().parse(manifestFixture(utf8 = false))
        assertEquals("com.example.game", result.packageName)
        assertEquals("Example Game", result.applicationLabel)
    }

    @Test fun leavesResourceReferencesUnresolvedUntilResourceTableParsing() {
        val result = BinaryAndroidManifestParser().parse(manifestFixture(labelAsResource = true))
        assertEquals("@0x7f010001", result.applicationLabel)
        assertTrue(result.warnings.any { it.contains("resource reference") })
    }

    @Test fun rejectsMalformedAndOversizedDocuments() {
        val parser = BinaryAndroidManifestParser()
        assertTrue(runCatching { parser.parse("not xml".toByteArray()) }.exceptionOrNull() is BinaryAndroidManifestParser.ParseException)
        assertTrue(runCatching { parser.parse(byteArrayOf(3, 0, 8, 0, 64, 0, 0, 0)) }.exceptionOrNull() is BinaryAndroidManifestParser.ParseException)
        assertTrue(runCatching { BinaryAndroidManifestParser(maxBytes = 8).parse(manifestFixture()) }.exceptionOrNull() is BinaryAndroidManifestParser.ParseException)
    }

    private fun manifestFixture(labelAsResource: Boolean = false, utf8: Boolean = true): ByteArray {
        val strings = listOf("manifest", "package", "com.example.game", "split", "demo", "versionCode", "42",
            "versionName", "1.2.3", "uses-sdk", "minSdkVersion", "23", "targetSdkVersion", "35",
            "application", "label", "Example Game", "uses-permission", "name", "android.permission.INTERNET")
        val pool = stringPool(strings, utf8)
        val root = startElement(strings.indexOf("manifest"), listOf(
            strAttr(strings.indexOf("package"), strings.indexOf("com.example.game")),
            strAttr(strings.indexOf("split"), strings.indexOf("demo")),
            strAttr(strings.indexOf("versionCode"), strings.indexOf("42")),
            strAttr(strings.indexOf("versionName"), strings.indexOf("1.2.3"))))
        val sdk = startElement(strings.indexOf("uses-sdk"), listOf(
            strAttr(strings.indexOf("minSdkVersion"), strings.indexOf("23")),
            strAttr(strings.indexOf("targetSdkVersion"), strings.indexOf("35"))))
        val label = if (labelAsResource) attr(strings.indexOf("label"), -1, 0x01, 0x7f010001)
            else strAttr(strings.indexOf("label"), strings.indexOf("Example Game"))
        val app = startElement(strings.indexOf("application"), listOf(label))
        val permission = startElement(strings.indexOf("uses-permission"), listOf(
            strAttr(strings.indexOf("name"), strings.indexOf("android.permission.INTERNET"))))
        return chunk(0x0003, 8, pool + root + sdk + app + permission)
    }

    private data class Attr(val name: Int, val raw: Int, val type: Int, val data: Int)
    private fun strAttr(name: Int, value: Int) = attr(name, value, 0x03, value)
    private fun attr(name: Int, raw: Int, type: Int, data: Int) = Attr(name, raw, type, data)

    private fun startElement(name: Int, attrs: List<Attr>): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.writeShortLe(0x0102); d.writeShortLe(16); d.writeIntLe(36 + attrs.size * 20)
        d.writeIntLe(1); d.writeIntLe(-1); d.writeIntLe(-1); d.writeIntLe(name)
        d.writeShortLe(20); d.writeShortLe(20); d.writeShortLe(attrs.size)
        d.writeShortLe(0); d.writeShortLe(0); d.writeShortLe(0)
        attrs.forEach { a ->
            d.writeIntLe(-1); d.writeIntLe(a.name); d.writeIntLe(a.raw)
            d.writeShortLe(8); d.writeByte(0); d.writeByte(a.type); d.writeIntLe(a.data)
        }
        return out.toByteArray()
    }

    private fun stringPool(strings: List<String>, utf8: Boolean): ByteArray {
        val encoded = strings.map { value ->
            ByteArrayOutputStream().also { out ->
                val d = DataOutputStream(out)
                if (utf8) {
                    val bytes = value.toByteArray(Charsets.UTF_8)
                    d.writeLength8(value.length)
                    d.writeLength8(bytes.size)
                    d.write(bytes)
                    d.writeByte(0)
                } else {
                    val bytes = value.toByteArray(Charsets.UTF_16LE)
                    d.writeShortLe(value.length)
                    d.write(bytes)
                    d.writeShortLe(0)
                }
            }.toByteArray()
        }
        val offsets = mutableListOf<Int>()
        var cursor = 0
        encoded.forEach { offsets += cursor; cursor += it.size }
        val header = 28
        val start = header + strings.size * 4
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.writeShortLe(1); d.writeShortLe(header); d.writeIntLe(start + cursor)
        d.writeIntLe(strings.size); d.writeIntLe(0); d.writeIntLe(if (utf8) 0x100 else 0)
        d.writeIntLe(start); d.writeIntLe(0)
        offsets.forEach { d.writeIntLe(it) }
        encoded.forEach(d::write)
        return out.toByteArray()
    }

    private fun DataOutputStream.writeLength8(value: Int) {
        if (value < 0x80) writeByte(value) else { writeByte(((value ushr 8) and 0x7f) or 0x80); writeByte(value and 0xff) }
    }
    private fun chunk(type: Int, header: Int, body: ByteArray) = ByteArrayOutputStream().also { out ->
        val d = DataOutputStream(out)
        d.writeShortLe(type); d.writeShortLe(header); d.writeIntLe(header + body.size); d.write(body)
    }.toByteArray()
    private fun DataOutputStream.writeShortLe(v: Int) { writeByte(v and 255); writeByte((v ushr 8) and 255) }
    private fun DataOutputStream.writeIntLe(v: Int) { writeByte(v and 255); writeByte((v ushr 8) and 255); writeByte((v ushr 16) and 255); writeByte((v ushr 24) and 255) }
}
