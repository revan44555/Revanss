package com.revanss.app.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProviderModel(
    val id: String,
    val name: String,
    val isFree: Boolean
)

/** Lists chat-capable models from the selected provider catalog. */
class ProviderModelsClient(
    private val preset: AIProviderPreset,
    private val apiKey: String = "",
    private val transport: ProviderTransport = UrlConnectionTransport()
) {
    private val requestUrl: String = when (preset) {
        AIProviderPreset.OPENROUTER ->
            "${preset.modelsEndpoint}?endpoints=%2Fapi%2Fv1%2Fchat%2Fcompletions&limit=1000"
        AIProviderPreset.NVIDIA -> preset.modelsEndpoint
    }

    suspend fun listModels(): List<ProviderModel> {
        Diagnostics.info("models", "Model listesi isteniyor", "sağlayıcı ${preset.displayName}")
        return try {
            fetchModels().also { models ->
                Diagnostics.info("models", "Model listesi alındı", "${models.size} sohbet modeli · ${models.count { it.isFree }} ücretsiz")
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Diagnostics.error("models", error.message ?: "Model listesi alınamadı", error.javaClass.simpleName)
            throw error
        }
    }

    private suspend fun fetchModels(): List<ProviderModel> = withContext(Dispatchers.IO) {
        val headers = mutableMapOf<String, String>()
        if (apiKey.isNotBlank() && preset == AIProviderPreset.OPENROUTER) {
            headers["Authorization"] = "Bearer $apiKey"
        }
        val response = transport.send(
            ProviderHttpRequest(
                url = requestUrl,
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
        if (preset == AIProviderPreset.NVIDIA) {
            return@withContext NvidiaCatalogParser.parse(response.body)
        }
        val root = MinimalJson.parseOrNull(response.body) as? Map<*, *>
            ?: error("Model list response is not valid JSON.")
        val data = root["data"] as? List<*>
            ?: error("Model list response has no data array.")
        data.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = map["id"] as? String ?: return@mapNotNull null
            val endpoints = (map["endpoints"] as? List<*>)
                ?: (map["supported_endpoints"] as? List<*>)
            val supportsChat = when {
                endpoints != null -> endpoints.any { it.toString().endsWith(preset.chatPath) }
                else -> true
            }
            if (!supportsChat) return@mapNotNull null
            val pricing = map["pricing"] as? Map<*, *>
            ProviderModel(
                id = id,
                name = map["name"] as? String ?: id,
                isFree = id.endsWith(":free") || isZeroPrice(pricing?.get("prompt"))
            )
        }.distinctBy { it.id }
            .sortedWith(compareBy<ProviderModel> { !it.isFree }.thenBy { it.name.lowercase() })
    }

    private fun isZeroPrice(value: Any?): Boolean = when (value) {
        is Number -> value.toDouble() == 0.0
        is String -> value.toDoubleOrNull() == 0.0
        else -> false
    }
}
