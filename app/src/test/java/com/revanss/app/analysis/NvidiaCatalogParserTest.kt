package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NvidiaCatalogParserTest {
    @Test
    fun parsesOnlyChatRowsAndNormalizesModelIds() {
        val body = """
            | Model | Endpoint |
            | [minimaxai / minimax-m3.1-flash](https://example.test/model) | [Create a chat completion](https://example.test/chat) |
            | [nvidia / embed-1b](https://example.test/embed) | [Create an embedding](https://example.test/embedding) |
            | google / gemma-3-12b-it | Creates a model response for the given chat conversation. |
            | [moonshotai / kimi-k3](https://example.test/kimi) | [Request response from the model](https://example.test/kimi-chat) |
            | [qwen / qwen2.5-coder-32b-instruct](https://example.test/qwen) | [Creates a model response](https://example.test/qwen-chat) |
            | [minimaxai / minimax-m3.1-flash](https://example.test/duplicate) | [Creates a model response for the given chat conversation.](https://example.test/chat-2) |
            | [thinking machines / inkling](https://example.test/inkling) | [Creates a model response for the given chat conversation.](https://example.test/inkling-chat) |
        """.trimIndent()

        val models = NvidiaCatalogParser.parse(body)

        assertEquals(
            listOf(
                "google/gemma-3-12b-it",
                "minimaxai/minimax-m3.1-flash",
                "moonshotai/kimi-k3",
                "qwen/qwen2.5-coder-32b-instruct",
                "thinkingmachines/inkling"
            ),
            models.map { it.id }
        )
        assertEquals(models.map { it.id }, models.map { it.name })
        assertFalse(models.any { it.isFree })
        assertFalse(models.any { model -> model.id.any { char -> char.isWhitespace() } })
    }

    @Test
    fun ignoresHeadersAndRowsWithoutChatEndpoint() {
        val body = """
            | Model | Endpoint |
            | :---- | :---- |
            | [nvidia / decision](https://example.test/decision) | [Structured decisions](https://example.test/decisions) |
            | [nvidia / gliner-pii](https://example.test/pii) | [Extract named entities from text](https://example.test/pii) |
            | [nvidia / llama-3.1-nemoguard-8b-content-safety](https://example.test/safety) | [Creates a model response for the given chat conversation.](https://example.test/safety-chat) |
            | [nvidia / llama-3.1-nemotron-safety-guard-8b-v3](https://example.test/guard) | [Creates a model response for the given chat conversation.](https://example.test/guard-chat) |
            | not a table row |
        """.trimIndent()

        assertEquals(emptyList<ProviderModel>(), NvidiaCatalogParser.parse(body))
    }
}
