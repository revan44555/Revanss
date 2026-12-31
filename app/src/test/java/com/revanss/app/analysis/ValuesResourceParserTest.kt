package com.revanss.app.analysis

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValuesResourceParserTest {
    private val parser = ValuesResourceParser()

    @Test
    fun parsesStringsArraysPluralsAndFlags() {
        val xml = """
            <resources>
                <string name="title">Welcome, %1${'$'}s</string>
                <string name="internal" translatable="false">Build id</string>
                <string name="markup">Tap <b>Start</b></string>
                <string-array name="modes"><item>Easy</item><item>Hard</item></string-array>
                <plurals name="coins"><item quantity="one">%d coin</item><item quantity="other">%d coins</item></plurals>
            </resources>
        """.trimIndent()

        val entries = parser.parse(ByteArrayInputStream(xml.toByteArray()))
        assertEquals(7, entries.size)
        assertEquals("Welcome, %1\$s", entries[0].value)
        assertFalse(entries[1].translatable)
        assertTrue(entries[2].hasMarkup)
        assertEquals(listOf("b"), entries[2].markupTags)
        assertEquals("modes[1]", entries[4].name)
        assertEquals("one", entries[5].quantity)
        assertEquals("other", entries[6].quantity)
    }

    @Test
    fun distinguishesIntegerArraysFromTranslatableStringArrays() {
        val xml = """
            <resources>
                <string-array name="labels"><item>Start</item></string-array>
                <integer-array name="levels"><item>10</item><item>20</item></integer-array>
            </resources>
        """.trimIndent()

        val entries = parser.parse(ByteArrayInputStream(xml.toByteArray()))
        assertEquals(3, entries.size)
        assertEquals(ValuesResourceParser.Kind.STRING_ARRAY, entries[0].kind)
        assertTrue(entries[0].translatable)
        assertEquals(ValuesResourceParser.Kind.INTEGER_ARRAY, entries[1].kind)
        assertFalse(entries[1].translatable)
        assertEquals("20", entries[2].value)
    }

    @Test
    fun rejectsDoctypeAndExternalEntityPayloads() {
        val xml = """<!DOCTYPE resources [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <resources><string name="leak">&xxe;</string></resources>"""
        val failure = runCatching {
            parser.parse(ByteArrayInputStream(xml.toByteArray()))
        }.exceptionOrNull()
        assertTrue(failure != null)
    }

    @Test
    fun decodesUtf16InputWithByteOrderMark() {
        val xml = "<resources><string name=\"title\">Merhaba</string></resources>"
        val entries = parser.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_16)))
        assertEquals(1, entries.size)
        assertEquals("Merhaba", entries[0].value)
    }

    @Test
    fun rejectsLowercaseDoctypeDeclaration() {
        val xml = "<!doctype resources><resources><string name=\"a\">A</string></resources>"
        val failure = runCatching {
            parser.parse(ByteArrayInputStream(xml.toByteArray()))
        }.exceptionOrNull()
        assertTrue(failure != null)
    }

    @Test
    fun rejectsUnexpectedRoot() {
        val failure = runCatching {
            parser.parse(ByteArrayInputStream("<not-resources/>".toByteArray()))
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }
}
