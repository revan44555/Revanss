package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderConfigCleanKeyTest {

    @Test
    fun `plain key is unchanged`() {
        assertEquals("sk-or-v1-abc123", ProviderConfig.cleanApiKey("sk-or-v1-abc123"))
    }

    @Test
    fun `surrounding whitespace and line breaks are removed`() {
        assertEquals("nvapi-xyz", ProviderConfig.cleanApiKey("  nvapi-xyz\n\t"))
    }

    @Test
    fun `zero-width and non-ascii characters copied with the key are removed`() {
        assertEquals("sk-abcdef", ProviderConfig.cleanApiKey("\u200Bsk-abc\uFEFFdef\u00A0"))
    }

    @Test
    fun `inner spaces are removed`() {
        assertEquals("sk-abcdef", ProviderConfig.cleanApiKey("sk-abc def"))
    }

    @Test
    fun `blank input becomes empty`() {
        assertEquals("", ProviderConfig.cleanApiKey(" \u200B \n"))
    }
}
