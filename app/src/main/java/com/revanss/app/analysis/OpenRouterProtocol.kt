package com.revanss.app.analysis

/** Pure-Kotlin OpenRouter chat-completions protocol mapping. */
object OpenRouterProtocol {
    fun buildRequestBody(model: String, systemPrompt: String, sourceText: String): String = buildString {
        append("{\"model\":").append(MinimalJson.quote(model))
        append(",\"messages\":[")
        append("{\"role\":\"system\",\"content\":").append(MinimalJson.quote(systemPrompt)).append("},")
        append("{\"role\":\"user\",\"content\":").append(MinimalJson.quote(sourceText)).append("}]")
        append("}")
    }

    /** Extracts choices[0].message.content, or null when the payload has another shape. */
    fun parseContent(body: String): String? {
        val root = MinimalJson.parseOrNull(body) as? Map<*, *> ?: return null
        val choices = root["choices"] as? List<*> ?: return null
        val first = choices.firstOrNull() as? Map<*, *> ?: return null
        val message = first["message"] as? Map<*, *> ?: return null
        return message["content"] as? String
    }

    /** Extracts error.message for non-2xx responses. */
    fun parseError(body: String): String? {
        val root = MinimalJson.parseOrNull(body) as? Map<*, *> ?: return null
        val error = root["error"] as? Map<*, *> ?: return null
        return error["message"] as? String
    }
}
