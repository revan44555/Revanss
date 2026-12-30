package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanToTranslationMemoryMapperTest {
    @Test
    fun selectsExactLocaleAndOnlyTranslatableResources() {
        val manifest = ScanManifest(
            resources = listOf(
                resource("res-title", null, "Default"),
                resource("res-title", "en", "English"),
                resource("res-title", "tr", "Turkish"),
                resource("res-internal", null, "Internal", translatable = false)
            ),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")

        assertEquals(1, result.resourceSegments)
        assertEquals("English", result.segments.single().sourceText)
        assertEquals(TranslationMemoryEngine.Status.DRAFT, result.segments.single().status)
        assertEquals("", result.segments.single().targetText)
    }

    @Test
    fun fallsBackToDefaultResourceWhenSourceLocaleIsMissing() {
        val manifest = ScanManifest(
            resources = listOf(resource("res-default", null, "Default")),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en-US", "tr")

        assertEquals("Default", result.segments.single().sourceText)
        assertEquals("en-US", result.segments.single().sourceLocale)
    }

    @Test
    fun mapsHardcodedTextAndPreservesPlaceholderSignature() {
        val token = "%1" + '$' + "s"
        val manifest = ScanManifest(
            resources = emptyList(),
            sourceStrings = listOf(
                sourceString("src-good", "Main.kt", 12, "Hello $token", "TRANSLATABLE", listOf(token)),
                sourceString("src-tech", "Main.kt", 13, "https://example.com", "TECHNICAL")
            )
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")

        assertEquals(1, result.hardcodedSegments)
        assertEquals(token, result.segments.single().placeholderSignature)
        assertEquals("HARDCODED_SCAN:Main.kt:12", result.segments.single().provenance)
    }

    @Test
    fun retainsEachRepeatedTranslatableUseSiteAsItsOwnContextualDraft() {
        val manifest = ScanManifest(
            resources = emptyList(),
            sourceStrings = listOf(
                sourceString("src-menu", "Menu.kt", 8, "Continue", "DUPLICATE"),
                sourceString("src-dialog", "Dialog.kt", 31, "Continue", "DUPLICATE"),
                sourceString("src-url", "Web.kt", 5, "https://example.com", "TECHNICAL"),
                sourceString("src-token", "Format.kt", 6, "%1" + '$' + "s", "PROTECTED"),
                sourceString("src-short", "Button.kt", 7, "OK", "UNCERTAIN")
            )
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")
        val repeated = result.segments.sortedBy { it.provenance }

        assertEquals(2, result.hardcodedSegments)
        assertEquals(2, repeated.size)
        assertEquals(setOf("Continue"), repeated.map { it.sourceText }.toSet())
        assertEquals(
            setOf("HARDCODED_SCAN:Dialog.kt:31", "HARDCODED_SCAN:Menu.kt:8"),
            repeated.map { it.provenance }.toSet()
        )
        assertEquals(2, repeated.map { it.id }.distinct().size)
        assertEquals(2, repeated.map { it.contextKey }.distinct().size)
        assertTrue(repeated.all { it.status == TranslationMemoryEngine.Status.DRAFT })
    }

    @Test
    fun keepsIdsStableAndCanOmitHardcodedStrings() {
        val manifest = ScanManifest(
            resources = listOf(resource("res-one", null, "Play")),
            sourceStrings = listOf(sourceString("src-one", "Screen.kt", 1, "Play", "TRANSLATABLE"))
        )

        val first = ScanToTranslationMemoryMapper.map(manifest, "en", "tr", includeHardcoded = false)
        val second = ScanToTranslationMemoryMapper.map(manifest, "en", "tr", includeHardcoded = false)

        assertEquals(first.segments.map { it.id }, second.segments.map { it.id })
        assertEquals(1, first.segments.size)
        assertFalse(first.segments.any { it.provenance.startsWith("HARDCODED_SCAN:") })
    }

    @Test
    fun mapsIcuNamedAndNumericMessageFormatPlaceholders() {
        val manifest = ScanManifest(
            resources = listOf(
                resource(
                    "res-plural", null,
                    "{count, plural, one {# file} other {# files}}"
                ),
                resource("res-number", null, "Item {0, number}"),
                resource("res-template", null, "Hello \${user.name}")
            ),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")
        val plural = result.segments.single { it.resourceId == "res-plural" }
        val numeric = result.segments.single { it.resourceId == "res-number" }
        val template = result.segments.single { it.resourceId == "res-template" }

        assertTrue(plural.placeholderSignature.contains("{count,plural}"))
        assertTrue(numeric.placeholderSignature.contains("{0,number}"))
        assertTrue(template.placeholderSignature.contains("\${user.name}"))
    }

    @Test
    fun pluralQuantitySegmentsRemainUniqueWithSharedResourceId() {
        val manifest = ScanManifest(
            resources = listOf(
                resource("res-coins", null, "%d coin").copy(kind = "PLURAL", quantity = "one"),
                resource("res-coins", null, "%d coins").copy(kind = "PLURAL", quantity = "other")
            ),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")

        assertEquals(2, result.resourceSegments)
        assertEquals(1, result.segments.map { it.resourceId }.distinct().size)
        assertEquals(2, result.segments.map { it.id }.distinct().size)
        assertEquals(
            setOf("one", "other"),
            result.segments.map { it.contextKey.substringAfterLast(":") }.toSet()
        )
    }

    @Test
    fun keepsConfigurationVariantsSeparate() {
        val manifest = ScanManifest(
            resources = listOf(
                resource("res-title", null, "Default").copy(path = "res/values/strings.xml"),
                resource("res-title", "en", "English").copy(path = "res/values-en/strings.xml"),
                resource("res-title", null, "Night").copy(path = "res/values-night/strings.xml"),
                resource("res-title", "en", "English night").copy(path = "res/values-en-night/strings.xml")
            ),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")

        assertEquals(2, result.resourceSegments)
        assertEquals(setOf("English", "English night"), result.segments.map { it.sourceText }.toSet())
        assertEquals(2, result.segments.map { it.id }.distinct().size)
        assertEquals(2, result.segments.map { it.contextKey }.distinct().size)
    }

    @Test
    fun keepsPluralQuantityLastForConfigurationVariants() {
        val manifest = ScanManifest(
            resources = listOf(
                resource("res-coins", null, "%d coin").copy(
                    path = "res/values-night/strings.xml", kind = "PLURAL", quantity = "one"
                ),
                resource("res-coins", null, "%d coins").copy(
                    path = "res/values-night/strings.xml", kind = "PLURAL", quantity = "other"
                )
            ),
            sourceStrings = emptyList()
        )

        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr")

        assertEquals(2, result.resourceSegments)
        assertEquals(2, result.segments.map { it.id }.distinct().size)
        assertTrue(result.segments.all { it.contextKey.contains(":night:") })
        assertEquals(
            setOf("one", "other"),
            result.segments.map { it.contextKey.substringAfterLast(':') }.toSet()
        )
    }

    @Test
    fun rejectsSameLocalePair() {
        val manifest = ScanManifest(resources = emptyList(), sourceStrings = emptyList())

        val failure = runCatching {
            ScanToTranslationMemoryMapper.map(manifest, "en", "en")
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("locale"))
    }

    private fun resource(
        id: String,
        locale: String?,
        value: String,
        translatable: Boolean = true
    ) = ScanManifest.ResourceItem(
        id = id,
        path = "res/values/strings.xml",
        locale = locale,
        name = "title",
        kind = "STRING",
        value = value,
        translatable = translatable,
        formatted = true,
        quantity = null,
        hasMarkup = false,
        markupTags = emptyList()
    )

    private fun sourceString(
        id: String,
        path: String,
        line: Int,
        value: String,
        classification: String,
        protectedTokens: List<String> = emptyList()
    ) = ScanManifest.SourceStringItem(
        id = id,
        path = path,
        line = line,
        attribute = "Compose Text",
        value = value,
        confidence = "HIGH",
        classification = classification,
        reason = "test fixture",
        protectedTokens = protectedTokens
    )
}
