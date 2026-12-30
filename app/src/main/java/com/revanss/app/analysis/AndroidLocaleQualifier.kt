package com.revanss.app.analysis

import java.util.Locale

object AndroidLocaleQualifier {
    fun toLanguageTag(qualifier: String): String? {
        val value = qualifier.trim().replace('_', '-')
        if (value.isBlank()) return null
        val tag = if (value.startsWith("b+", ignoreCase = true)) {
            val parts = value.split('+').drop(1).toMutableList()
            if (parts.isEmpty() || !parts.first().matches(Regex("(?i)^[a-z]{2,3}$"))) return null
            parts[parts.lastIndex] = parts.last().substringBefore('-')
            parts.joinToString("-")
        } else {
            val parts = value.split('-')
            val language = parts.firstOrNull()?.takeIf { it.matches(Regex("(?i)^[a-z]{2,3}$")) } ?: return null
            val normalized = mutableListOf(language)
            parts.drop(1).forEach { part ->
                when {
                    part.matches(Regex("(?i)^r[a-z]{2}$")) -> normalized += part.substring(1).uppercase(Locale.ROOT)
                    part.matches(Regex("(?i)^[a-z]{4}$")) -> normalized += part.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
                    part.matches(Regex("(?i)^[a-z]{2}$")) -> normalized += part.uppercase(Locale.ROOT)
                    part.matches(Regex("^\\d{3}$")) -> normalized += part
                }
            }
            normalized.joinToString("-")
        }
        return Locale.forLanguageTag(tag).toLanguageTag().takeIf { it != "und" }
    }
}
