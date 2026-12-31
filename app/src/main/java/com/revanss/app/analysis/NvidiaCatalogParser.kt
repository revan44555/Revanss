package com.revanss.app.analysis

object NvidiaCatalogParser {
    fun parse(body: String): List<ProviderModel> = body.lineSequence()
        .mapNotNull(::parseRow)
        .distinctBy { it.id }
        .sortedBy { it.id.lowercase() }
        .toList()

    private fun parseRow(line: String): ProviderModel? {
        val cells = line.split('|').map { it.trim() }
        if (cells.size < 4) return null
        val model = linkText(cells[1])
        val endpoint = linkText(cells[2])
        if (model.isBlank() || model.equals("Model", ignoreCase = true) || model.startsWith(":")) return null
        val id = model.replace(Regex("\\s*/\\s*"), "/").replace("`", "").trim()
        if (!id.contains('/')) return null
        if (isTaskSpecificModel(id) || !isChatEndpoint(endpoint)) return null
        return ProviderModel(id = id, name = id, isFree = false)
    }

    private fun isTaskSpecificModel(id: String): Boolean {
        val value = id.lowercase()
        return listOf("safety", "guard", "jailbreak", "pii", "moderation", "topic-control")
            .any { value.contains(it) }
    }

    private fun isChatEndpoint(endpoint: String): Boolean {
        val value = endpoint.lowercase()
        val nonChatTerms = listOf(
            "embedding", "rerank", "decision", "decider", "extract named entities",
            "classify", "jailbreak", "moderation", "text-to-speech", "speech-to-text",
            "image generation", "video generation", "retrieval"
        )
        if (nonChatTerms.any { value.contains(it) }) return false
        return value.contains("chat") || value.contains("model response") ||
            value.contains("request response")
    }

    private fun linkText(cell: String): String {
        val value = cell.trim()
        val start = value.indexOf('[')
        val end = if (start >= 0) value.indexOf("](", start) else -1
        return if (start >= 0 && end > start) value.substring(start + 1, end) else value
    }
}
