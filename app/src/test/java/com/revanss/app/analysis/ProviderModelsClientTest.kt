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
            """{"data":[{"id":"nvidia/model-a"},{"id":"nvidia/model-b:free"}]}"""
        )
        val models = ProviderModelsClient(AIProviderPreset.NVIDIA, transport = transport)
            .listModels()

        assertEquals("nvidia/model-b:free", models[0].id)
        assertTrue(models[0].isFree)
        assertEquals("nvidia/model-a", models[1].id)
        assertEquals("nvidia/model-a", models[1].name)
        assertFalse(models[1].isFree)
    }

    @Test
    fun request_usesGetAndPresetEndpoint() = runBlocking {
        val transport = catalog("""{"data":[]}""")
        ProviderModelsClient(AIProviderPreset.NVIDIA, apiKey = "nvidia-key", transport = transport)
            .listModels()

        val sent = transport.lastRequest!!
        assertEquals("GET", sent.method)
        assertEquals("https://integrate.api.nvidia.com/v1/models", sent.url)
        assertEquals("Bearer nvidia-key", sent.headers["Authorization"])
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
    fun excludesExplicitNonChatModelsAndMarksUnknownNvidiaCapability() = runBlocking {
        val transport = catalog(
            """{"data":[
                {"id":"nvidia/chat","supported_endpoints":["/v1/chat/completions"]},
                {"id":"nvidia/decision","supported_endpoints":["/v1/decisions"]},
                {"id":"nvidia/embed"}
            ]}"""
        )

        val models = ProviderModelsClient(AIProviderPreset.NVIDIA, transport = transport).listModels()

        assertEquals(listOf("nvidia/chat", "nvidia/embed"), models.map { it.id })
        assertEquals(true, models[0].supportsChat)
        assertNull(models[1].supportsChat)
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
        assertEquals(true, models.single().supportsChat)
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
