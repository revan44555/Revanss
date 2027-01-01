package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Test

class LogRecordTest {

    @Test
    fun `record survives a json round trip including newlines and quotes`() {
        val original = LogRecord(
            epochMillis = 1_700_000_000_123L,
            level = LogLevel.WARN,
            category = "http",
            message = "HTTP 410 · \"gone\"",
            details = "line one\nline \"two\"\tTab"
        )
        assertEquals(original, LogRecord.fromJsonLine(original.toJsonLine()))
    }

    @Test
    fun `record without details round trips with null details`() {
        val original = LogRecord(1L, LogLevel.INFO, "ui", "Ayarlar açıldı", null)
        val parsed = LogRecord.fromJsonLine(original.toJsonLine())
        assertEquals(original, parsed)
        assertNull(parsed!!.details)
    }

    @Test
    fun `broken lines are skipped instead of throwing`() {
        assertNull(LogRecord.fromJsonLine("{not json"))
        assertNull(LogRecord.fromJsonLine("{\"t\":1,\"l\":\"NOPE\",\"c\":\"x\",\"m\":\"y\"}"))
        assertNull(LogRecord.fromJsonLine(""))
    }

    @Test
    fun `bearer tokens are masked`() {
        val masked = LogRedactor.redact("Authorization: Bearer abc.def-123_xyz")
        assertEquals("Authorization: Bearer ***", masked)
    }

    @Test
    fun `known key formats are masked`() {
        val masked = LogRedactor.redact("key nvapi-ABCDEF123456 and sk-or-v1-secretvalue99 end")
        assertFalse(masked.contains("ABCDEF123456"))
        assertFalse(masked.contains("secretvalue99"))
    }

    @Test
    fun `json secret fields are masked but other fields are kept`() {
        val masked = LogRedactor.redact("{\"api_key\":\"nvapi-xyz12345\",\"model\":\"deepseek\"}")
        assertEquals("{\"api_key\":\"***\",\"model\":\"deepseek\"}", masked)
    }
}
