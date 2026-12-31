package com.revanss.app.analysis

/**
 * Minimal dependency-free JSON reader/writer for provider protocols. Supports
 * objects, arrays, strings, numbers, booleans and null. Parsing failures return
 * null through [parseOrNull] so callers can treat malformed payloads as errors.
 */
private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

private fun Char.isAsciiHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

internal object MinimalJson {
    /** Hard cap against stack overflow on deeply nested untrusted JSON. */
    const val MAX_NESTING_DEPTH = 100

    fun parseOrNull(text: String): Any? = runCatching { Parser(text).parse() }.getOrNull()

    fun quote(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {
        private var index = 0
        private var depth = 0

        private fun enterNested() {
            depth++
            require(depth <= MAX_NESTING_DEPTH) { "JSON nesting exceeds $MAX_NESTING_DEPTH levels." }
        }

        fun parse(): Any? {
            val value = parseValue()
            skipWhitespace()
            require(index == text.length) { "Trailing content at $index." }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            require(index < text.length) { "Unexpected end of input." }
            return when (text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            enterNested()
            try {
                expect('{')
                val result = linkedMapOf<String, Any?>()
                skipWhitespace()
                if (consume('}')) return result
                while (true) {
                    skipWhitespace()
                    val key = parseString()
                    skipWhitespace()
                    expect(':')
                    result[key] = parseValue()
                    skipWhitespace()
                    if (consume('}')) return result
                    expect(',')
                }
            } finally {
                depth--
            }
        }

        private fun parseArray(): List<Any?> {
            enterNested()
            try {
                expect('[')
                val result = mutableListOf<Any?>()
                skipWhitespace()
                if (consume(']')) return result
                while (true) {
                    result += parseValue()
                    skipWhitespace()
                    if (consume(']')) return result
                    expect(',')
                }
            } finally {
                depth--
            }
        }

        private fun parseString(): String {
            expect('"')
            val result = StringBuilder()
            while (index < text.length) {
                when (val char = text[index++]) {
                    '"' -> return result.toString()
                    '\\' -> {
                        require(index < text.length) { "Unterminated escape." }
                        when (val escaped = text[index++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(index + 4 <= text.length) { "Invalid unicode escape." }
                                val hex = text.substring(index, index + 4)
                                require(hex.all { it.isAsciiHexDigit() }) { "Invalid unicode escape." }
                                result.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape: $escaped")
                        }
                    }
                    else -> result.append(char)
                }
            }
            throw IllegalArgumentException("Unterminated string.")
        }

        private fun parseNumber(): Number {
            val start = index
            if (index < text.length && text[index] == '-') index++
            val integerStart = index
            while (index < text.length && text[index].isAsciiDigit()) index++
            require(index > integerStart) { "Invalid number at $start." }
            var floating = false
            if (index < text.length && text[index] == '.') {
                floating = true
                index++
                val fractionStart = index
                while (index < text.length && text[index].isAsciiDigit()) index++
                require(index > fractionStart) { "Invalid number at $start." }
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                floating = true
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                val exponentStart = index
                while (index < text.length && text[index].isAsciiDigit()) index++
                require(index > exponentStart) { "Invalid number at $start." }
            }
            val raw = text.substring(start, index)
            // Integers outside Long range fall back to Double instead of failing the whole document.
            return if (floating) raw.toDouble() else raw.toLongOrNull() ?: raw.toDouble()
        }

        private fun <T> parseLiteral(literal: String, value: T): T {
            require(text.startsWith(literal, index)) { "Invalid literal at $index." }
            index += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun expect(char: Char) {
            require(index < text.length && text[index] == char) { "Expected '$char' at $index." }
            index++
        }

        private fun consume(char: Char): Boolean {
            if (index < text.length && text[index] == char) {
                index++
                return true
            }
            return false
        }
    }
}
