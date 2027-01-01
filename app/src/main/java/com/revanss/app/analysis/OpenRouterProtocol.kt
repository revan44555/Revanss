package com.revanss.app.analysis

/** Pure-Kotlin OpenRouter chat-completions protocol mapping. */
object OpenRouterProtocol {
    /** Per-request generation settings. Null fields are omitted from the body. */
    data class ChatOptions(
        val temperature: Double? = null,
        val maxTokens: Int? = null,
        /** Turns reasoning off via chat_template_kwargs (NVIDIA Nemotron 3 models). */
        val disableReasoning: Boolean = false
    )

    /** First choice of a chat completion: its text and why generation stopped. */
    data class ChatChoice(val content: String?, val finishReason: String?)

    fun buildRequestBody(
        model: String,
        systemPrompt: String,
        sourceText: String,
        options: ChatOptions = ChatOptions()
    ): String = buildString {
        append("{\"model\":").append(MinimalJson.quote(model))
        append(",\"messages\":[")
        append("{\"role\":\"system\",\"content\":").append(MinimalJson.quote(systemPrompt)).append("},")
        append("{\"role\":\"user\",\"content\":").append(MinimalJson.quote(sourceText)).append("}]")
        options.temperature?.let { append(",\"temperature\":").append(it) }
        options.maxTokens?.let { append(",\"max_tokens\":").append(it) }
        if (options.disableReasoning) {
            append(",\"chat_template_kwargs\":{\"enable_thinking\":false}")
        }
        append("}")
    }

    /** Reads choices[0] including finish_reason; null when the payload has another shape. */
    fun parseChoice(body: String): ChatChoice? {
        val root = MinimalJson.parseOrNull(body) as? Map<*, *> ?: return null
        val choices = root["choices"] as? List<*> ?: return null
        val first = choices.firstOrNull() as? Map<*, *> ?: return null
        val message = first["message"] as? Map<*, *>
        return ChatChoice(
            content = message?.get("content") as? String,
            finishReason = first["finish_reason"] as? String
        )
    }

    /** Extracts choices[0].message.content, or null when the payload has another shape. */
    fun parseContent(body: String): String? {
        val root = MinimalJson.parseOrNull(body) as? Map<*, *> ?: return null
        val choices = root["choices"] as? List<*> ?: return null
        val first = choices.firstOrNull() as? Map<*, *> ?: return null
        val message = first["message"] as? Map<*, *> ?: return null
        return message["content"] as? String
    }

    /**
     * Best human-readable reason for a non-2xx response. Providers disagree on the shape:
     * OpenRouter uses error.message, others use top-level message/detail/title, list-style
     * validation errors, or plain text and HTML. Returning the raw body beats returning nothing.
     */
    fun parseError(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        val root = MinimalJson.parseOrNull(trimmed) as? Map<*, *>
            ?: return trimmed.take(MAX_ERROR_CHARS)
        when (val error = root["error"]) {
            is Map<*, *> -> {
                val message = error["message"] as? String
                // OpenRouter's generic "Provider returned error" hides the real reason in metadata.raw.
                val raw = (error["metadata"] as? Map<*, *>)?.get("raw") as? String
                val combined = listOfNotNull(message, raw?.takeIf { it != message })
                    .joinToString(" — ")
                if (combined.isNotBlank()) return combined.take(MAX_ERROR_CHARS)
            }
            is String -> return error.take(MAX_ERROR_CHARS)
        }
        for (key in listOf("message", "detail", "title")) {
            when (val value = root[key]) {
                is String -> return value.take(MAX_ERROR_CHARS)
                is List<*> -> {
                    val messages = value.mapNotNull { (it as? Map<*, *>)?.get("msg") as? String }
                    if (messages.isNotEmpty()) return messages.joinToString("; ").take(MAX_ERROR_CHARS)
                }
            }
        }
        return trimmed.take(MAX_ERROR_CHARS)
    }

    private const val MAX_ERROR_CHARS = 400
}
