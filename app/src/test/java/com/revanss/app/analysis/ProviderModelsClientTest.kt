package com.revanss.app.analysis

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProviderModelsClientTest {
    private class FakeTransport(private val response: ProviderHttpResponse) : ProviderTransport {
        var lastRequest: ProviderHttpRequest? = null

        override fun send(request: ProviderHttpRequest): ProviderHttpResponse {
            lastRequest = request
            return response
        }
    }

    private fun catalog(body: String) = FakeTransport(ProviderHttpResponse(200, body))

    @Test
    fun listsModelsWithFreeFirstSorting() = runBlocking {
        val transport = catalog(
            """{"data":[
                {"id":"vendor/paid","name":"Paid Model","pricing":{"prompt":"0.5"}},
                {"id":"vendor/free:free","name":"Free Model","pricing":{"prompt":"0"}}
            ]}"""
        )
        val models = ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport)
            .listModels()

        assertEquals(2, models.size)
        assertEquals("vendor/free:free", models[0].id)
        assertTrue(models[0].isFree)
        assertEquals("Paid Model", models[1].name)
        assertFalse(models[1].isFree)
    }

    @Test
    fun freeDetectedByPricingOrSuffixAndNameFallsBackToId() = runBlocking {
        val transport = catalog(
            """{"data":[{"id":"vendor/model-a"},{"id":"vendor/model-b:free"}]}"""
        )
        val models = ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport)
            .listModels()

        assertEquals("vendor/model-b:free", models[0].id)
        assertTrue(models[0].isFree)
        assertEquals("vendor/model-a", models[1].id)
        assertEquals("vendor/model-a", models[1].name)
        assertFalse(models[1].isFree)
    }

    @Test
    fun duplicateModelIdsAreShownOnlyOnce() = runBlocking {
        val transport = catalog(
            """{"data":[
                {"id":"vendor/chat","name":"Chat Model"},
                {"id":"vendor/chat","name":"Chat Model"}
            ]}"""
        )

        val models = ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport)
            .listModels()

        assertEquals(listOf("vendor/chat"), models.map { it.id })
    }

    @Test
    fun nvidiaUsesOfficialLlmCatalogWithoutSendingApiKey() = runBlocking {
        val transport = catalog(
            "| [minimaxai / minimax-m3.1-flash](https://example.test/model) | [Create a chat completion](https://example.test/chat) |\n" +
                "| [thinking machines / inkling](https://example.test/inkling) | [Creates a model response for the given chat conversation.](https://example.test/inkling-chat) |"
        )
        val models = ProviderModelsClient(
            AIProviderPreset.NVIDIA,
            apiKey = "nvidia-key",
            transport = transport
        ).listModels()

        assertEquals(listOf("minimaxai/minimax-m3.1-flash", "thinkingmachines/inkling"), models.map { it.id })
        val sent = transport.lastRequest!!
        assertEquals("GET", sent.method)
        assertEquals("https://docs.api.nvidia.com/nim/reference/llm-apis.md", sent.url)
        assertNull(sent.headers["Authorization"])
    }

    @Test
    fun blankKey_omitsAuthorizationHeader() = runBlocking {
        val transport = catalog("""{"data":[]}""")
        ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport).listModels()

        assertNull(transport.lastRequest!!.headers["Authorization"])
        assertEquals(
            "https://openrouter.ai/api/v1/models?endpoints=%2Fapi%2Fv1%2Fchat%2Fcompletions&limit=1000",
            transport.lastRequest!!.url
        )
    }

    @Test
    fun openRouterExcludesModelsWithoutChatEndpoint() = runBlocking {
        val transport = catalog(
            """{"data":[
                {"id":"vendor/embed","endpoints":["/api/v1/embeddings"]},
                {"id":"vendor/chat","endpoints":["/api/v1/chat/completions"]}
            ]}"""
        )

        val models = ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport).listModels()

        assertEquals(listOf("vendor/chat"), models.map { it.id })
    }

    @Test
    fun numericZeroPricingIsDetectedAsFree() = runBlocking {
        val transport = catalog("""{"data":[{"id":"vendor/zero","pricing":{"prompt":0}}]}""")

        val models = ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport).listModels()

        assertTrue(models.single().isFree)
    }

    @Test
    fun httpError_includesStatusAndMessage() = runBlocking {
        val transport = FakeTransport(
            ProviderHttpResponse(401, """{"error":{"message":"Invalid API key"}}""")
        )
        try {
            ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport).listModels()
            fail("expected failure")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("HTTP 401"))
            assertTrue(expected.message.orEmpty().contains("Invalid API key"))
        }
    }

    @Test
    fun malformedResponse_fails() = runBlocking {
        val transport = catalog("not json")
        try {
            ProviderModelsClient(AIProviderPreset.OPENROUTER, transport = transport).listModels()
            fail("expected failure")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("not valid JSON"))
        }
    }
}
