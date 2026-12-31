package com.revanss.app.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProviderModel(
    val id: String,
    val name: String,
    val isFree: Boolean
)

/** Lists chat models from an OpenAI-compatible provider catalog (OpenRouter, NVIDIA). */
class ProviderModelsClient(
    private val preset: AIProviderPreset,
    private val apiKey: String = "",
    private val transport: ProviderTransport = UrlConnectionTransport()
) {
    suspend fun listModels(): List<ProviderModel> = withContext(Dispatchers.Default) {
        val headers = mutableMapOf<String, String>()
        if (apiKey.isNotBlank()) {
            headers["Authorization"] = "Bearer $apiKey"
        }
        val response = transport.send(
            ProviderHttpRequest(
                url = preset.modelsEndpoint,
                method = "GET",
                headers = headers,
                body = ""
            )
        )
        if (response.statusCode !in 200..299) {
            val detail = OpenRouterProtocol.parseError(response.body)
            error(
                "Model list request failed (HTTP ${response.statusCode})" +
                    detail?.let { ": $it" }.orEmpty()
            )
        }
        val root = MinimalJson.parseOrNull(response.body) as? Map<*, *>
            ?: error("Model list response is not valid JSON.")
        val data = root["data"] as? List<*>
            ?: error("Model list response has no data array.")
        data.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = map["id"] as? String ?: return@mapNotNull null
            val pricing = map["pricing"] as? Map<*, *>
            ProviderModel(
                id = id,
                name = map["name"] as? String ?: id,
                isFree = id.endsWith(":free") || pricing?.get("prompt") == "0"
            )
        }.sortedWith(compareBy<ProviderModel> { !it.isFree }.thenBy { it.name.lowercase() })
    }
}
