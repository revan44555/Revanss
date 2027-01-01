package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderErrorParseTest {

    @Test
    fun `openrouter style error message is used`() {
        assertEquals(
            "Missing Authentication header",
            OpenRouterProtocol.parseError("{\"error\":{\"message\":\"Missing Authentication header\",\"code\":401}}")
        )
    }

    @Test
    fun `top level message and detail fields are used`() {
        assertEquals("Model is retired", OpenRouterProtocol.parseError("{\"message\":\"Model is retired\"}"))
        assertEquals("Not found", OpenRouterProtocol.parseError("{\"detail\":\"Not found\"}"))
    }

    @Test
    fun `list style validation errors are joined`() {
        val body = "{\"detail\":[{\"msg\":\"field required\"},{\"msg\":\"bad model\"}]}"
        assertEquals("field required; bad model", OpenRouterProtocol.parseError(body))
    }

    @Test
    fun `plain text and html bodies are returned instead of dropped`() {
        assertEquals("Gone", OpenRouterProtocol.parseError("Gone"))
        assertTrue(OpenRouterProtocol.parseError("<html>410</html>")!!.contains("410"))
    }

    @Test
    fun `empty body gives no reason`() {
        assertNull(OpenRouterProtocol.parseError("   "))
    }

    @Test
    fun `long reasons are capped`() {
        val long = "x".repeat(2_000)
        assertTrue(OpenRouterProtocol.parseError(long)!!.length <= 400)
    }

    @Test
    fun `openrouter generic error keeps the upstream reason from metadata raw`() {
        val body = "{\"error\":{\"message\":\"Provider returned error\",\"code\":429," +
            "\"metadata\":{\"raw\":\"model is temporarily rate-limited upstream\"}}}"
        assertEquals(
            "Provider returned error — model is temporarily rate-limited upstream",
            OpenRouterProtocol.parseError(body)
        )
    }
}
