package com.revanss.app.analysis

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic mutation tests for the binary parsers that read untrusted APK
 * content. Malformed input must be rejected with an IllegalArgumentException or
 * IllegalStateException; any other exception type, or a single slow parse, is a
 * robustness bug (out-of-bounds read, overflow, runaway loop).
 */
class ParserMutationTest {

    @Test
    fun dexStringTableRejectsMutatedInputOnlyWithExpectedExceptions() {
        val seeds = listOf(
            FuzzSeeds.buildDex(listOf("Main menu", "A\u0000B", "Game \uD83D\uDE80", "Bu bir test")),
            FuzzSeeds.buildDex(emptyList())
        )
        assertUnexpectedFree(seeds, ITERATIONS) { DexStringTableInspector().inspect(it) }
    }

    @Test
    fun manifestParserRejectsMutatedInputOnlyWithExpectedExceptions() {
        val seeds = listOf(
            FuzzSeeds.manifestFixture(),
            FuzzSeeds.manifestFixture(labelAsResource = true),
            FuzzSeeds.manifestFixture(utf8 = false)
        )
        assertUnexpectedFree(seeds, ITERATIONS) { BinaryAndroidManifestParser().parse(it) }
    }

    private fun assertUnexpectedFree(seeds: List<ByteArray>, iterations: Int, parse: (ByteArray) -> Unit) {
        val rnd = Random(SEED)
        val problems = mutableListOf<String>()
        repeat(iterations) { i ->
            val input = mutate(seeds[i % seeds.size], rnd)
            val started = System.nanoTime()
            try {
                parse(input)
            } catch (expected: IllegalArgumentException) {
                // Rejected as malformed: the intended outcome.
            } catch (expected: IllegalStateException) {
                // Rejected as malformed: the intended outcome.
            } catch (e: Throwable) {
                problems += "${e.javaClass.name}: ${e.message}"
            }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            if (elapsedMs > SLOW_PARSE_MS) problems += "slow parse: ${elapsedMs}ms"
        }
        assertTrue("Unexpected parser failures: ${problems.distinct().take(5)}", problems.isEmpty())
    }

    private fun mutate(seed: ByteArray, rnd: Random): ByteArray {
        var bytes = seed.copyOf()
        repeat(1 + rnd.nextInt(MAX_MUTATIONS)) {
            when (rnd.nextInt(6)) {
                0 -> if (bytes.isNotEmpty()) bytes[rnd.nextInt(bytes.size)] = rnd.nextInt(256).toByte()
                1 -> if (bytes.size > 4) {
                    val p = rnd.nextInt(bytes.size - 3)
                    val v = rnd.nextInt().toByte()
                    repeat(4) { bytes[p + it] = v }
                }
                2 -> bytes = bytes.copyOf(rnd.nextInt(bytes.size + 1))
                3 -> if (bytes.size >= 4) {
                    // Overwrite a little-endian int: targets length and offset fields.
                    val p = rnd.nextInt(bytes.size - 3)
                    val v = listOf(0, 1, -1, Int.MAX_VALUE, Int.MIN_VALUE, bytes.size, bytes.size * 2, 0x7fff).random(rnd)
                    for (i in 0..3) bytes[p + i] = (v ushr (8 * i)).toByte()
                }
                4 -> {
                    val p = rnd.nextInt(bytes.size + 1)
                    bytes = bytes.copyOfRange(0, p) + byteArrayOf(rnd.nextInt(256).toByte()) + bytes.copyOfRange(p, bytes.size)
                }
                5 -> if (bytes.size >= 2) {
                    val p = rnd.nextInt(bytes.size - 1)
                    val v = rnd.nextInt(65536)
                    bytes[p] = v.toByte()
                    bytes[p + 1] = (v shr 8).toByte()
                }
            }
        }
        return bytes
    }

    private companion object {
        const val ITERATIONS = 3_000
        const val MAX_MUTATIONS = 6
        const val SLOW_PARSE_MS = 2_000L
        const val SEED = 12_345L
    }
}

internal object FuzzSeeds {
    data class EncodedString(val utf16Length: Int, val bytes: ByteArray)
    fun buildDex(strings: List<String>): ByteArray = buildDexEncoded(
        strings.map { EncodedString(it.length, encodeModifiedUtf8(it)) }
    )

    fun buildDexEncoded(strings: List<EncodedString>): ByteArray {
        val stringIdsOffset = 0x70
        val dataOffset = stringIdsOffset + strings.size * 4
        val data = ByteArrayOutputStream()
        val offsets = strings.map { encoded ->
            val offset = dataOffset + data.size()
            writeUleb128(data, encoded.utf16Length)
            data.write(encoded.bytes)
            offset
        }
        val fileSize = dataOffset + data.size()
        val bytes = ByteArray(fileSize)
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(32, fileSize)
        header.putInt(36, 0x70)
        header.putInt(40, 0x12345678)
        header.putInt(56, strings.size)
        header.putInt(60, if (strings.isEmpty()) 0 else stringIdsOffset)
        header.putInt(104, data.size())
        header.putInt(108, dataOffset)
        offsets.forEachIndexed { index, offset -> header.putInt(stringIdsOffset + index * 4, offset) }
        data.toByteArray().copyInto(bytes, dataOffset)
        return bytes
    }

    fun encodeModifiedUtf8(value: String): ByteArray {
        val output = ByteArrayOutputStream()
        value.forEach { ch ->
            val code = ch.code
            when {
                code == 0 -> { output.write(0xc0); output.write(0x80) }
                code <= 0x7f -> output.write(code)
                code <= 0x7ff -> {
                    output.write(0xc0 or (code shr 6))
                    output.write(0x80 or (code and 0x3f))
                }
                else -> {
                    output.write(0xe0 or (code shr 12))
                    output.write(0x80 or ((code shr 6) and 0x3f))
                    output.write(0x80 or (code and 0x3f))
                }
            }
        }
        output.write(0)
        return output.toByteArray()
    }

    fun writeUleb128(output: ByteArrayOutputStream, value: Int) {
        var remaining = value
        do {
            var next = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) next = next or 0x80
            output.write(next)
        } while (remaining != 0)
    }
    fun manifestFixture(labelAsResource: Boolean = false, utf8: Boolean = true): ByteArray {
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

    data class Attr(val name: Int, val raw: Int, val type: Int, val data: Int)
    fun strAttr(name: Int, value: Int) = attr(name, value, 0x03, value)
    fun attr(name: Int, raw: Int, type: Int, data: Int) = Attr(name, raw, type, data)

    fun startElement(name: Int, attrs: List<Attr>): ByteArray {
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

    fun stringPool(strings: List<String>, utf8: Boolean): ByteArray {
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

    fun DataOutputStream.writeLength8(value: Int) {
        if (value < 0x80) writeByte(value) else { writeByte(((value ushr 8) and 0x7f) or 0x80); writeByte(value and 0xff) }
    }
    fun chunk(type: Int, header: Int, body: ByteArray) = ByteArrayOutputStream().also { out ->
        val d = DataOutputStream(out)
        d.writeShortLe(type); d.writeShortLe(header); d.writeIntLe(header + body.size); d.write(body)
    }.toByteArray()
    fun DataOutputStream.writeShortLe(v: Int) { writeByte(v and 255); writeByte((v ushr 8) and 255) }
    fun DataOutputStream.writeIntLe(v: Int) { writeByte(v and 255); writeByte((v ushr 8) and 255); writeByte((v ushr 16) and 255); writeByte((v ushr 24) and 255) }
}
