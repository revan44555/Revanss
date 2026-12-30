package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException

class DexStringTableInspectorTest {
    @Test
    fun readsAsciiNullAndSupplementaryUnicodeStrings() {
        val bytes = buildDex(listOf("Main menu", "A\u0000B", "Game \uD83D\uDE80"))
        val report = DexStringTableInspector().inspect(bytes)
        assertEquals("035", report.version)
        assertEquals(3, report.declaredStringCount)
        assertEquals(listOf("Main menu", "A\u0000B", "Game \uD83D\uDE80"), report.strings.map { it.value })
        assertEquals(9 + 3 + 7, report.decodedCharacterCount)
    }

    @Test
    fun rejectsMalformedModifiedUtf8AndOffsets() {
        val malformed = buildDexEncoded(listOf(EncodedString(1, byteArrayOf(0xc1.toByte(), 0x81.toByte(), 0))))
        assertTrue(runCatching { DexStringTableInspector().inspect(malformed) }.exceptionOrNull()
            is DexStringTableInspector.ParseException)

        val invalidOffset = buildDex(listOf("text"))
        ByteBuffer.wrap(invalidOffset).order(ByteOrder.LITTLE_ENDIAN).putInt(112, invalidOffset.size + 10)
        assertTrue(runCatching { DexStringTableInspector().inspect(invalidOffset) }.exceptionOrNull()
            is DexStringTableInspector.ParseException)
    }

    @Test
    fun enforcesInputAndStringBudgets() {
        val bytes = buildDex(listOf("one", "two"))
        assertTrue(runCatching { DexStringTableInspector(maxDexBytes = 112).inspect(bytes) }.isFailure)
        assertTrue(runCatching { DexStringTableInspector(maxStrings = 1).inspect(bytes) }.isFailure)
        assertTrue(runCatching { DexStringTableInspector(maxTotalCharacters = 4).inspect(bytes) }.isFailure)
    }

    @Test
    fun rejectsStringTableOverlapAndInvalidDataSectionBounds() {
        val overlapping = buildDex(listOf("text"))
        ByteBuffer.wrap(overlapping).order(ByteOrder.LITTLE_ENDIAN).putInt(108, 112)
        assertTrue(runCatching { DexStringTableInspector().inspect(overlapping) }.exceptionOrNull()
            is DexStringTableInspector.ParseException)

        val truncatedDataSection = buildDex(listOf("text"))
        ByteBuffer.wrap(truncatedDataSection).order(ByteOrder.LITTLE_ENDIAN).putInt(104, 1)
        assertTrue(runCatching { DexStringTableInspector().inspect(truncatedDataSection) }.exceptionOrNull()
            is DexStringTableInspector.ParseException)
    }

    @Test
    fun propagatesCancellationBetweenStrings() {
        var checks = 0
        val failure = runCatching {
            DexStringTableInspector().inspect(buildDex(listOf("one", "two"))) {
                checks++
                if (checks >= 2) throw CancellationException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
    }

    private data class EncodedString(val utf16Length: Int, val bytes: ByteArray)

    private fun buildDex(strings: List<String>): ByteArray = buildDexEncoded(
        strings.map { EncodedString(it.length, encodeModifiedUtf8(it)) }
    )

    private fun buildDexEncoded(strings: List<EncodedString>): ByteArray {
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

    private fun encodeModifiedUtf8(value: String): ByteArray {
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

    private fun writeUleb128(output: ByteArrayOutputStream, value: Int) {
        var remaining = value
        do {
            var next = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) next = next or 0x80
            output.write(next)
        } while (remaining != 0)
    }
}
