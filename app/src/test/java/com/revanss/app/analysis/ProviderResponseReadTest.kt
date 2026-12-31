package com.revanss.app.analysis

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderResponseReadTest {

    @Test
    fun `body within the limit is returned whole`() {
        val (text, truncated) = ByteArrayInputStream("hello".toByteArray()).readAtMost(10)
        assertEquals("hello", text)
        assertFalse(truncated)
    }

    @Test
    fun `body exactly at the limit is not reported as truncated`() {
        val (text, truncated) = ByteArrayInputStream("hello".toByteArray()).readAtMost(5)
        assertEquals("hello", text)
        assertFalse(truncated)
    }

    @Test
    fun `body over the limit is cut and flagged`() {
        val (text, truncated) = ByteArrayInputStream("hello world".toByteArray()).readAtMost(5)
        assertEquals("hello", text)
        assertTrue(truncated)
    }

    @Test
    fun `multibyte text is decoded after reading`() {
        val (text, truncated) = ByteArrayInputStream("Türkçe".toByteArray(Charsets.UTF_8)).readAtMost(64)
        assertEquals("Türkçe", text)
        assertFalse(truncated)
    }
}
