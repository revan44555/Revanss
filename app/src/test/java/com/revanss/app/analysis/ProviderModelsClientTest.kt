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
        assertEquals("https://openrouter.ai/api/v1/models", transport.lastRequest!!.url)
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
