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
                <string name="title">Welcome, %1$s</string>
                <string name="internal" translatable="false">Build id</string>
                <string name="markup">Tap <b>Start</b></string>
                <string-array name="modes"><item>Easy</item><item>Hard</item></string-array>
                <plurals name="coins"><item quantity="one">%d coin</item><item quantity="other">%d coins</item></plurals>
            </resources>
        """.trimIndent()

        val entries = parser.parse(ByteArrayInputStream(xml.toByteArray()))
        assertEquals(7, entries.size)
        assertEquals("Welcome, %1$s", entries[0].value)
        assertFalse(entries[1].translatable)
        assertTrue(entries[2].hasMarkup)
        assertEquals("modes[1]", entries[4].name)
        assertEquals("other", entries[5].quantity)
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
    fun rejectsUnexpectedRoot() {
        val failure = runCatching {
            parser.parse(ByteArrayInputStream("<not-resources/>".toByteArray()))
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }
}
