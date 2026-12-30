package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceQaAnalyzerTest {
    private val analyzer = ResourceQaAnalyzer()

    @Test
    fun detectsPlaceholderMarkupMissingExtraAndEmptyResources() {
        val resources = listOf(
            item("title", null, "Welcome %1${'$'}s <b>player</b>", listOf("b")),
            item("title", "tr", "Hoş geldin %s <i>oyuncu</i>", listOf("i")),
            item("empty", null, "   "),
            item("only_default", null, "Default only"),
            item("only_tr", "tr", "Sadece Türkçe")
        )

        val findings = analyzer.analyze(resources)

        assertTrue(findings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(findings.any { it.code == "MARKUP_MISMATCH" })
        assertTrue(findings.any { it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == "res-only_default" })
        assertTrue(findings.any { it.code == "EXTRA_LOCALE_RESOURCE" && it.resourceId == "res-only_tr" })
        assertTrue(findings.any { it.code == "EMPTY_RESOURCE" && it.resourceId == "res-empty" })
    }

    @Test
    fun reportsDuplicateKeysWithinSameLocaleButNotAcrossLocales() {
        val findings = analyzer.analyze(listOf(
            item("same", null, "Default one"),
            item("same", null, "Default two"),
            item("same", "tr", "Türkçe")
        ))

        assertEquals(1, findings.count { it.code == "DUPLICATE_RESOURCE_KEY" })
    }

    @Test
    fun ignoresFormattingTokensWhenFormattedIsExplicitlyFalse() {
        val findings = analyzer.analyze(listOf(
            item("literal", null, "100%", formatted = false),
            item("literal", "tr", "%100", formatted = false)
        ))

        assertTrue(findings.none { it.code == "PLACEHOLDER_MISMATCH" })
    }

    private fun item(
        name: String,
        locale: String?,
        value: String,
        markupTags: List<String> = emptyList(),
        formatted: Boolean? = null
    ) = ScanManifest.ResourceItem(
        id = "res-$name",
        path = "app/src/main/res/values${locale?.let { "-$it" }.orEmpty()}/strings.xml",
        locale = locale,
        name = name,
        kind = "STRING",
        value = value,
        translatable = true,
        formatted = formatted,
        quantity = null,
        hasMarkup = markupTags.isNotEmpty(),
        markupTags = markupTags
    )
}
