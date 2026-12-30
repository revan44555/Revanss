package com.revanss.app.analysis

import java.util.Locale

object AndroidLocaleQualifier {
    data class ParsedQualifier(
        val locale: String?,
        val configuration: String
    )

    private val language = Regex("(?i)^[a-z]{2,3}$")
    private val legacyRegion = Regex("(?i)^r[a-z]{2}$")
    private val shortRegion = Regex("(?i)^[a-z]{2}$")
    private val script = Regex("^[A-Z][a-z]{3}$")
    private val numericRegion = Regex("^\\d{3}$")
    private val bcp47 = Regex("(?i)^b\\+([a-z]{2,3}(?:\\+[a-z]{4})?(?:\\+(?:[a-z]{2}|\\d{3}))?)(?:-(.*))?$")

    fun toLanguageTag(qualifier: String): String? = parse(qualifier).locale

    fun parse(qualifier: String): ParsedQualifier {
        val value = qualifier.trim().replace('_', '-')
        if (value.isBlank()) return ParsedQualifier(null, "")
        if (value.startsWith("b+", ignoreCase = true)) return parseBcp47(value)

        val parts = value.split('-')
        val languagePart = parts.firstOrNull()?.takeIf { language.matches(it) }
            ?: return ParsedQualifier(null, value)
        val localeParts = mutableListOf(languagePart.lowercase(Locale.ROOT))
        var index = 1
        if (index < parts.size && legacyRegion.matches(parts[index])) {
            localeParts += parts[index].substring(1).uppercase(Locale.ROOT)
            index++
        } else if (index < parts.size && shortRegion.matches(parts[index])) {
            localeParts += parts[index].uppercase(Locale.ROOT)
            index++
        }
        if (index < parts.size && script.matches(parts[index])) {
            localeParts += parts[index].lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            index++
            if (index < parts.size && legacyRegion.matches(parts[index])) {
                localeParts += parts[index].substring(1).uppercase(Locale.ROOT)
                index++
            } else if (index < parts.size && shortRegion.matches(parts[index])) {
                localeParts += parts[index].uppercase(Locale.ROOT)
                index++
            }
        }
        if (index < parts.size && numericRegion.matches(parts[index])) {
            localeParts += parts[index]
            index++
        }
        return ParsedQualifier(canonical(localeParts.joinToString("-")), parts.drop(index).joinToString("-"))
    }

    fun configurationFromPath(path: String): String {
        val parts = path.split('/')
        val resIndex = parts.indexOf("res")
        if (resIndex < 0) return ""
        val folder = parts.getOrNull(resIndex + 1) ?: return ""
        if (folder == "values" || !folder.startsWith("values-")) return ""
        return parse(folder.removePrefix("values-")).configuration
    }

    private fun parseBcp47(value: String): ParsedQualifier {
        val match = bcp47.matchEntire(value) ?: return ParsedQualifier(null, value)
        val tag = match.groupValues[1].replace('+', '-')
        return ParsedQualifier(canonical(tag), match.groupValues[2])
    }

    private fun canonical(tag: String): String? =
        Locale.forLanguageTag(tag).toLanguageTag().takeIf { it != "und" }
}
