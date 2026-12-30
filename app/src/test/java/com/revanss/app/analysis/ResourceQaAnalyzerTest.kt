package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceQaAnalyzerTest {
    private val analyzer = ResourceQaAnalyzer()

    @Test
    fun detectsPlaceholderMarkupMissingExtraAndEmptyResources() {
        val resources = listOf(
            item("title", null, "Welcome %1\$s <b>player</b>", listOf("b")),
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

    @Test
    fun detectsMissingOtherAndInvalidPluralCategoriesWithoutComparingLocaleCategorySets() {
        val resources = listOf(
            pluralItem("gems", null, "one", "%d gem"),
            pluralItem("gems", null, "other", "%d gems"),
            pluralItem("gems", "tr", "other", "%d mücevher"),
            pluralItem("tokens", "tr", "invalid", "%d jeton")
        )
        val findings = analyzer.analyze(resources)
        assertTrue(findings.none { it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == "res-gems" })
        assertTrue(findings.none { it.code == "PLURAL_MISSING_OTHER" && it.resourceId.startsWith("res-gems") })
        assertTrue(findings.any { it.code == "PLURAL_MISSING_OTHER" && it.resourceId.startsWith("res-tokens") })
        assertTrue(findings.any { it.code == "PLURAL_INVALID_QUANTITY" && it.resourceId.startsWith("res-tokens") })
    }

    @Test
    fun comparesPluralPlaceholdersOnlyForSharedQuantityCategories() {
        val compatible = analyzer.analyze(listOf(
            pluralItem("gems", null, "one", "%d gem"),
            pluralItem("gems", null, "other", "%d gems"),
            pluralItem("gems", "tr", "other", "%d mücevher")
        ))
        assertTrue(compatible.none {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-gems"
        })
        assertTrue(compatible.none {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == "res-gems"
        })

        val incompatible = analyzer.analyze(listOf(
            pluralItem("gems", null, "one", "%d gem"),
            pluralItem("gems", null, "other", "%d gems"),
            pluralItem("gems", "tr", "other", "%s mücevher")
        ))
        assertTrue(incompatible.any {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-gems"
        })
    }

    @Test
    fun detectsDuplicatePluralQuantityWithinOneLocale() {
        val findings = analyzer.analyze(listOf(
            pluralItem("coins", null, "one", "%d coin"),
            pluralItem("coins", null, "one", "%d piece"),
            pluralItem("coins", null, "other", "%d coins")
        ))

        assertTrue(findings.any {
            it.code == "DUPLICATE_RESOURCE_KEY" && it.resourceId == "res-coins"
        })
    }

    @Test
    fun preservesOrderForUnindexedPrintfTokensAndAllowsIndexedReordering() {
        val findings = analyzer.analyze(listOf(
            item("unindexed", null, "You have %s and %d"),
            item("unindexed", "tr", "%d ve %s"),
            item("indexed", null, "You have %1\$s and %2\$d"),
            item("indexed", "tr", "%2\$d için %1\$s")
        ))

        assertTrue(findings.any {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-unindexed"
        })
        assertTrue(findings.none {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-indexed"
        })
    }

    @Test
    fun detectsIcuNamedArgumentMismatchWhenPrintfTokensAreIdentical() {
        val findings = analyzer.analyze(listOf(
            item("formatted", null, "Hello %1\$s, {count, plural, one {# coin} other {# coins}}"),
            item("formatted", "tr", "Merhaba %1\$s, {amount, plural, one {# jeton} other {# jeton}}")
        ))
        assertTrue(findings.any { it.code == "PLACEHOLDER_MISMATCH" })
    }

    @Test
    fun detectsDollarBraceTemplatePlaceholderChanges() {
        val findings = analyzer.analyze(listOf(
            item("template", null, "Hello \${user.name}"),
            item("template", "tr", "Merhaba \${account.name}")
        ))
        assertTrue(findings.any { it.code == "PLACEHOLDER_MISMATCH" })
    }

    @Test
    fun detectsDifferentNumericMessageFormatArguments() {
        val findings = analyzer.analyze(listOf(
            item("numbered", null, "You have {0, number} coins."),
            item("numbered", "tr", "{1, number} jetonunuz var.")
        ))
        assertTrue(findings.any { it.code == "PLACEHOLDER_MISMATCH" })
    }

    @Test
    fun detectsIcuFormatTypeMismatch() {
        val findings = analyzer.analyze(listOf(
            item("typed", null, "Amount: {amount, number}"),
            item("typed", "tr", "Tutar: {amount, date}")
        ))
        assertTrue(findings.any { it.code == "PLACEHOLDER_MISMATCH" })
    }

    @Test
    fun ignoresIcuArgumentsInsideQuotedLiterals() {
        val findings = analyzer.analyze(listOf(
            item("quoted", null, "Write '{count}' literally."),
            item("quoted", "tr", "'{amount}' ifadesini aynen yaz.")
        ))
        assertTrue(findings.none { it.code == "PLACEHOLDER_MISMATCH" })
    }

    @Test
    fun ignoresSelectBranchTextButChecksNestedArguments() {
        val findings = analyzer.analyze(listOf(
            item("select_text", null, "{gender, select, male {Mr} other {Friend}}"),
            item("select_text", "tr", "{gender, select, male {Bay} other {Arkadaş}}"),
            item("select_arg", null, "{gender, select, male {Mr {firstName}} other {Friend}}"),
            item("select_arg", "tr", "{gender, select, male {Bay {displayName}} other {Arkadaş}}")
        ))
        assertTrue(findings.none {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-select_text"
        })
        assertTrue(findings.any {
            it.code == "PLACEHOLDER_MISMATCH" && it.resourceId == "res-select_arg"
        })
    }

    @Test
    fun qaMessagesInterpolateLocaleAndPluralQuantity() {
        val findings = analyzer.analyze(listOf(
            item("missing", null, "Default only"),
            pluralItem("invalid", "tr", "invalid", "value"),
            item("formatted", null, "Hello {count}"),
            item("formatted", "tr", "Merhaba {amount}")
        ))
        assertTrue(findings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.message.contains("'tr'")
        })
        assertTrue(findings.any {
            it.code == "PLURAL_INVALID_QUANTITY" && it.message.contains("'invalid'")
        })
        assertTrue(findings.any {
            it.code == "PLACEHOLDER_MISMATCH" && it.message.contains("'tr'")
        })
    }

    @Test
    fun comparesResourcesOnlyWithinTheSameConfiguration() {
        val findings = analyzer.analyze(listOf(
            item("title", null, "Default").copy(path = "app/src/main/res/values/strings.xml"),
            item("title", null, "Night").copy(path = "app/src/main/res/values-night/strings.xml"),
            item("title", "tr", "Varsayılan").copy(path = "app/src/main/res/values-tr/strings.xml"),
            item("title", "tr", "Gece").copy(path = "app/src/main/res/values-tr-night/strings.xml")
        ))

        assertTrue(findings.none { it.code == "DUPLICATE_RESOURCE_KEY" })
        assertTrue(findings.none { it.code == "MISSING_LOCALE_RESOURCE" })
        assertTrue(findings.none { it.code == "EXTRA_LOCALE_RESOURCE" })
    }

    @Test
    fun usesGlobalDefaultForCoverageWithoutMergingConfigurations() {
        val findings = analyzer.analyze(listOf(
            item("title", null, "Default").copy(path = "app/src/main/res/values/strings.xml"),
            item("title", "en-US", "Night").copy(path = "app/src/main/res/values-en-rUS-night/strings.xml"),
            item("title", "en-US", "V21").copy(path = "app/src/main/res/values-en-rUS-v21/strings.xml")
        ))

        assertTrue(findings.none { it.code == "DUPLICATE_RESOURCE_KEY" })
        assertTrue(findings.none { it.code == "EXTRA_LOCALE_RESOURCE" })
        assertTrue(findings.none { it.code == "MISSING_LOCALE_RESOURCE" })
    }

    private fun pluralItem(name: String, locale: String?, quantity: String, value: String) =
        item(name, locale, value).copy(
            id = "res-$name",
            kind = "PLURAL",
            quantity = quantity
        )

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
