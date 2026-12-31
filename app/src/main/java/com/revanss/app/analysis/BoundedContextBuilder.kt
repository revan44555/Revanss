package com.revanss.app.analysis

/**
 * Assembles a bounded translation context packet from user-approved inputs:
 * game synopsis, glossary terms, resource/module hints and neighboring
 * strings. Sections are included in priority order and every included item
 * counts against a hard character bound; once an item does not fit, no further
 * items are added and the packet is marked truncated.
 */
class BoundedContextBuilder(private val maxChars: Int = 4000) {
    init {
        require(maxChars >= 0) { "maxChars must not be negative." }
    }

    data class Input(
        val synopsis: String = "",
        val glossaryTerms: List<String> = emptyList(),
        val resourceHints: List<String> = emptyList(),
        val neighbors: List<String> = emptyList()
    )

    data class ContextPacket(
        val synopsis: String,
        val glossaryTerms: List<String>,
        val resourceHints: List<String>,
        val neighbors: List<String>,
        val totalChars: Int,
        val truncated: Boolean
    ) {
        /** Deterministic labeled text block suitable for a provider request. */
        fun toPromptText(): String = buildString {
            fun section(title: String, lines: List<String>) {
                if (lines.isEmpty()) return
                append('[').append(title).append(']')
                append('\n')
                lines.forEach { line ->
                    append(line)
                    append('\n')
                }
            }
            if (synopsis.isNotBlank()) {
                append("[Synopsis]\n")
                append(synopsis)
                append('\n')
            }
            section("Glossary", glossaryTerms)
            section("Resource hints", resourceHints)
            section("Neighboring strings", neighbors)
        }
    }

    fun build(input: Input): ContextPacket {
        var used = 0
        var truncated = false

        fun fits(text: String): Boolean {
            if (truncated) return false
            if (used + text.length > maxChars) {
                truncated = true
                return false
            }
            used += text.length
            return true
        }

        val synopsis = input.synopsis
        val includedSynopsis = if (synopsis.isBlank() || fits(synopsis)) synopsis else ""

        fun take(items: List<String>): List<String> {
            val result = mutableListOf<String>()
            items.forEach { item ->
                if (fits(item)) result += item
            }
            return result
        }

        return ContextPacket(
            synopsis = includedSynopsis,
            glossaryTerms = take(input.glossaryTerms),
            resourceHints = take(input.resourceHints),
            neighbors = take(input.neighbors),
            totalChars = used,
            truncated = truncated
        )
    }
}
