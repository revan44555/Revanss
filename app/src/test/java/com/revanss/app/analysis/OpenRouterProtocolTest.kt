package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterProtocolTest {
    @Test
    fun buildRequestBody_containsModelMessagesAndEscapes() {
        val body = OpenRouterProtocol.buildRequestBody(
            model = "nvidia/test:free",
            systemPrompt = "Translate \"carefully\"\nnow",
            sourceText = "Hello\t\"world\"\\"
        )

        assertTrue(body.contains("\"model\":\"nvidia/test:free\""))
        assertTrue(body.contains("\"role\":\"system\""))
        assertTrue(body.contains("\"role\":\"user\""))
        assertTrue(body.contains("\\\"carefully\\\""))
        assertTrue(body.contains("Hello\\t\\\"world\\\"\\\\"))
    }

    @Test
    fun buildRequestBody_roundTripsThroughParser() {
        val body = OpenRouterProtocol.buildRequestBody("m", "system", "source")
        val parsed = MinimalJson.parseOrNull(body) as Map<*, *>

        assertEquals("m", parsed["model"])
        val messages = parsed["messages"] as List<*>
        assertEquals(2, messages.size)
        assertEquals("source", (messages[1] as Map<*, *>)["content"])
    }

    @Test
    fun parseContent_extractsMessageContent() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"Merhaba \u00e7\u00e4\u011f\u00fc"}}]}"""

        assertEquals("Merhaba çäğü", OpenRouterProtocol.parseContent(body))
    }

    @Test
    fun parseContent_handlesMultilineAndEscapedContent() {
        val body = """{"choices":[{"message":{"content":"Line1\nLine2 \"quoted\""}}]}"""

        assertEquals("Line1\nLine2 \"quoted\"", OpenRouterProtocol.parseContent(body))
    }

    @Test
    fun parseContent_returnsNullForErrorShape() {
        val body = """{"error":{"message":"Invalid API key"}}"""

        assertNull(OpenRouterProtocol.parseContent(body))
    }

    @Test
    fun parseContent_returnsNullForMalformedJson() {
        assertNull(OpenRouterProtocol.parseContent("{not json"))
        assertNull(OpenRouterProtocol.parseContent(""))
    }

    @Test
    fun parseError_extractsErrorMessage() {
        val body = """{"error":{"message":"Invalid API key","code":"invalid_api_key"}}"""

        assertEquals("Invalid API key", OpenRouterProtocol.parseError(body))
    }

    @Test
    fun parseError_fallsBackToRawBodyWhenNoReasonIsPresent() {
        // The reason is never silently dropped: the raw body is the best available explanation.
        assertEquals("""{"choices":[]}""", OpenRouterProtocol.parseError("""{"choices":[]}"""))
        assertEquals("not json", OpenRouterProtocol.parseError("not json"))
    }

    @Test
    fun minimalJson_parsesScalarsAndNestedStructures() {
        val parsed = MinimalJson.parseOrNull(
            """{"a":[1,-2.5,true,false,null,"x"],"b":{"c":"d"}}"""
        ) as Map<*, *>

        val array = parsed["a"] as List<*>
        assertEquals(1L, array[0])
        assertEquals(-2.5, array[1])
        assertEquals(true, array[2])
        assertEquals(false, array[3])
        assertNull(array[4])
        assertEquals("x", array[5])
        assertEquals("d", (parsed["b"] as Map<*, *>)["c"])
    }

    @Test
    fun minimalJson_rejectsExcessiveNesting() {
        val deep = "[".repeat(150) + "1" + "]".repeat(150)
        assertNull(MinimalJson.parseOrNull(deep))
    }

    @Test
    fun minimalJson_acceptsReasonableNesting() {
        val nested = "[".repeat(50) + "1" + "]".repeat(50)
        assertTrue(MinimalJson.parseOrNull(nested) != null)
    }

    @Test
    fun minimalJson_quoteEscapesControlCharacters() {
        assertEquals("\"a\\nb\\t\\u0001\\\"\"", MinimalJson.quote("a\nb\t\u0001\""))
    }
}
