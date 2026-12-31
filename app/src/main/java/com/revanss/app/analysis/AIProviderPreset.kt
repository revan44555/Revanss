package com.revanss.app.analysis

/** Supported OpenAI-compatible AI providers for BYOK translation and model browsing. */
enum class AIProviderPreset(
    val id: String,
    val displayName: String,
    val modelsEndpoint: String,
    val chatEndpoint: String,
    val chatPath: String
) {
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        modelsEndpoint = "https://openrouter.ai/api/v1/models",
        chatEndpoint = "https://openrouter.ai/api/v1/chat/completions",
        chatPath = "/api/v1/chat/completions"
    ),
    NVIDIA(
        id = "nvidia",
        displayName = "NVIDIA",
        modelsEndpoint = "https://docs.api.nvidia.com/nim/reference/llm-apis.md",
        chatEndpoint = "https://integrate.api.nvidia.com/v1/chat/completions",
        chatPath = "/v1/chat/completions"
    );

    companion object {
        fun fromId(id: String?): AIProviderPreset =
            entries.firstOrNull { it.id == id } ?: OPENROUTER
    }
}
