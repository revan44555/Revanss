package com.revanss.app.analysis


/**
 * Read-only, bounded DEX string_ids/string_data reader.
 *
 * It does not load classes, interpret instructions, verify signatures/checksums or execute code.
 * DEX 041 container files and reverse-endian files are deliberately rejected for now.
 */
class DexStringTableInspector(
    private val maxDexBytes: Int = 32 * 1024 * 1024,
    private val maxStrings: Int = 500_000,
    private val maxTotalCharacters: Int = 4 * 1024 * 1024,
    private val maxStringCodeUnits: Int = 65_536,
    private val maxStringBytes: Int = 256 * 1024
) {
    data class DexString(val index: Int, val value: String)
    data class Report(
        val version: String,
        val declaredStringCount: Int,
        val strings: List<DexString>,
        val decodedCharacterCount: Int
    )

    class ParseException(message: String, cause: Throwable? = null) :
        IllegalArgumentException(message, cause)

    init {
        require(maxDexBytes >= HEADER_SIZE && maxStrings > 0 &&
            maxTotalCharacters > 0 && maxStringCodeUnits > 0 && maxStringBytes > 0)
    }

    fun inspect(bytes: ByteArray, cancellationCheck: () -> Unit = {}): Report {
        if (bytes.size < HEADER_SIZE || bytes.size > maxDexBytes) {
            throw ParseException("DEX is truncated or exceeds the configured size limit.")
        }
        cancellationCheck()
        if (bytes[0] != 'd'.code.toByte() || bytes[1] != 'e'.code.toByte() ||
            bytes[2] != 'x'.code.toByte() || bytes[3] != '\n'.code.toByte() ||
            bytes[7] != 0.toByte()
        ) {
            throw ParseException("Invalid DEX magic.")
        }
        val version = String(bytes, 4, 3, Charsets.US_ASCII)
        if (version !in SUPPORTED_VERSIONS) {
            throw ParseException("Unsupported DEX version: $version.")
        }

        val fileSize = readUInt(bytes, 32).toIntChecked("file_size")
        val headerSize = readUInt(bytes, 36)
        val endianTag = readUInt(bytes, 40)
        if (fileSize != bytes.size) throw ParseException("DEX file_size does not match the archive entry size.")
        if (headerSize != HEADER_SIZE.toLong()) throw ParseException("Invalid DEX header_size.")
        if (endianTag != STANDARD_ENDIAN_TAG) {
            throw ParseException("Unsupported DEX endian tag.")
        }

        val stringCount = readUInt(bytes, STRING_IDS_SIZE_OFFSET).toIntChecked("string_ids_size")
        val stringIdsOffset = readUInt(bytes, STRING_IDS_OFF_OFFSET).toIntChecked("string_ids_off")
        val dataSize = readUInt(bytes, DATA_SIZE_OFFSET).toIntChecked("data_size")
        val dataOffset = readUInt(bytes, DATA_OFF_OFFSET).toIntChecked("data_off")
        if (stringCount > maxStrings) throw ParseException("DEX string count exceeds the configured limit.")
        val dataEndLong = dataOffset.toLong() + dataSize.toLong()
        if (dataOffset < HEADER_SIZE || dataOffset % 4 != 0 || dataEndLong != fileSize.toLong()) {
            throw ParseException("DEX data section is outside the file bounds.")
        }
        val dataEnd = dataEndLong.toInt()
        if (stringCount == 0) {
            if (stringIdsOffset != 0) throw ParseException("Empty DEX string table has a non-zero offset.")
            return Report(version, 0, emptyList(), 0)
        }
        if (stringIdsOffset < HEADER_SIZE || stringIdsOffset % 4 != 0 ||
            stringIdsOffset.toLong() + stringCount.toLong() * 4L > dataOffset.toLong()
        ) {
            throw ParseException("DEX string_ids table is outside the file bounds.")
        }
        if (dataSize == 0) throw ParseException("DEX has string IDs but an empty data section.")

        val result = ArrayList<DexString>(stringCount)
        var totalCharacters = 0
        repeat(stringCount) { index ->
            cancellationCheck()
            val stringDataOffset = readUInt(bytes, stringIdsOffset + index * 4).toIntChecked("string_data_off")
            if (stringDataOffset < dataOffset || stringDataOffset >= dataOffset + dataSize) {
                throw ParseException("DEX string_data offset is outside the data section.")
            }
            val decoded = decodeStringData(bytes, stringDataOffset, dataEnd)
            if (decoded.length > maxTotalCharacters - totalCharacters) {
                throw ParseException("DEX decoded string data exceeds the configured character limit.")
            }
            totalCharacters += decoded.length
            result += DexString(index, decoded)
        }
        return Report(version, stringCount, result, totalCharacters)
    }

    private fun decodeStringData(bytes: ByteArray, offset: Int, dataEnd: Int): String {
        val cursor = Cursor(offset)
        val declaredLength = readUleb128(bytes, cursor, dataEnd)
        if (declaredLength > maxStringCodeUnits) {
            throw ParseException("DEX string exceeds the configured UTF-16 length limit.")
        }
        val output = StringBuilder(declaredLength)
        val start = cursor.offset
        while (cursor.offset < dataEnd && cursor.offset - start <= maxStringBytes) {
            val first = readUnsignedByte(bytes, cursor.offset++)
            if (first == 0) {
                if (output.length != declaredLength) {
                    throw ParseException("DEX modified UTF-8 length does not match utf16_size.")
                }
                return output.toString()
            }
            when {
                first in 0x01..0x7f -> output.append(first.toChar())
                first in 0xc0..0xdf -> {
                    val second = readContinuation(bytes, cursor, dataEnd)
                    val codeUnit = ((first and 0x1f) shl 6) or (second and 0x3f)
                    if (codeUnit == 0) {
                        if (first != 0xc0 || second != 0x80) {
                            throw ParseException("Invalid modified UTF-8 null encoding.")
                        }
                    } else if (codeUnit < 0x80) {
                        throw ParseException("Overlong modified UTF-8 sequence.")
                    }
                    output.append(codeUnit.toChar())
                }
                first in 0xe0..0xef -> {
                    val second = readContinuation(bytes, cursor, fileSize)
                    val third = readContinuation(bytes, cursor, fileSize)
                    val codeUnit = ((first and 0x0f) shl 12) or
                        ((second and 0x3f) shl 6) or (third and 0x3f)
                    if (codeUnit < 0x800) throw ParseException("Overlong modified UTF-8 sequence.")
                    output.append(codeUnit.toChar())
                }
                else -> throw ParseException("Invalid modified UTF-8 lead byte.")
            }
            if (output.length > declaredLength) {
                throw ParseException("DEX string exceeds its declared UTF-16 length.")
            }
        }
        throw ParseException("DEX string is unterminated or exceeds the encoded-byte limit.")
    }

    private fun readContinuation(bytes: ByteArray, cursor: Cursor, dataEnd: Int): Int {
        if (cursor.offset >= dataEnd) throw ParseException("Truncated modified UTF-8 sequence.")
        val value = readUnsignedByte(bytes, cursor.offset++)
        if (value !in 0x80..0xbf) throw ParseException("Invalid modified UTF-8 continuation byte.")
        return value
    }

    private fun readUleb128(bytes: ByteArray, cursor: Cursor, dataEnd: Int): Int {
        var result = 0L
        var shift = 0
        repeat(5) { index ->
            if (cursor.offset >= dataEnd) throw ParseException("Truncated DEX ULEB128 value.")
            val value = readUnsignedByte(bytes, cursor.offset++)
            result = result or ((value and 0x7f).toLong() shl shift)
            if ((value and 0x80) == 0) {
                if (result > Int.MAX_VALUE) throw ParseException("DEX ULEB128 value is too large.")
                return result.toInt()
            }
            if (index == 4) throw ParseException("DEX ULEB128 value is too long.")
            shift += 7
        }
        throw ParseException("Invalid DEX ULEB128 value.")
    }

    private fun readUInt(bytes: ByteArray, offset: Int): Long {
        if (offset < 0 || offset > bytes.size - 4) throw ParseException("DEX header/table offset is out of bounds.")
        return (readUnsignedByte(bytes, offset).toLong()) or
            (readUnsignedByte(bytes, offset + 1).toLong() shl 8) or
            (readUnsignedByte(bytes, offset + 2).toLong() shl 16) or
            (readUnsignedByte(bytes, offset + 3).toLong() shl 24)
    }

    private fun Long.toIntChecked(field: String): Int {
        if (this > Int.MAX_VALUE) throw ParseException("DEX $field exceeds the supported integer range.")
        return toInt()
    }

    private fun readUnsignedByte(bytes: ByteArray, offset: Int): Int {
        if (offset < 0 || offset >= bytes.size) throw ParseException("DEX read is outside file bounds.")
        return bytes[offset].toInt() and 0xff
    }

    private class Cursor(var offset: Int)

    private companion object {
        const val HEADER_SIZE = 0x70
        const val STRING_IDS_SIZE_OFFSET = 56
        const val STRING_IDS_OFF_OFFSET = 60
        const val DATA_SIZE_OFFSET = 104
        const val DATA_OFF_OFFSET = 108
        const val STANDARD_ENDIAN_TAG = 0x12345678L
        val SUPPORTED_VERSIONS = setOf("035", "037", "038", "039", "040")
    }
}
