package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MinimalJsonTest {

    @Test
    fun `unicode escape requires four hex digits`() {
        assertEquals("A", MinimalJson.parseOrNull("\"\\u0041\""))
        assertNull(MinimalJson.parseOrNull("\"\\u+041\""))
        assertNull(MinimalJson.parseOrNull("\"\\u-041\""))
        assertNull(MinimalJson.parseOrNull("\"\\u00G1\""))
    }

    @Test
    fun `integers beyond Long range do not invalidate the document`() {
        val parsed = MinimalJson.parseOrNull("{\"context_length\":99999999999999999999}") as Map<*, *>
        assertEquals(1.0e20, (parsed["context_length"] as Number).toDouble(), 0.0)
    }

    @Test
    fun `only ASCII digits form numbers`() {
        assertNull(MinimalJson.parseOrNull("[\u0661]"))
    }

    @Test
    fun `malformed numbers are rejected`() {
        assertNull(MinimalJson.parseOrNull("-"))
        assertNull(MinimalJson.parseOrNull("1."))
        assertNull(MinimalJson.parseOrNull("1e"))
    }

    @Test
    fun `valid numbers still parse`() {
        assertEquals(42L, MinimalJson.parseOrNull("42"))
        assertEquals(-7L, MinimalJson.parseOrNull("-7"))
        assertEquals(0.5, MinimalJson.parseOrNull("0.5"))
        assertEquals(1.5e3, MinimalJson.parseOrNull("1.5e3"))
    }
}
