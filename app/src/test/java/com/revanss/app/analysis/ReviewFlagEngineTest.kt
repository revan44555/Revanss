package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFlagEngineTest {
    private val engine = ReviewFlagEngine()

    private fun resource(
        name: String = "item_name",
        value: String = "Dragon Sword"
    ) = ScanManifest.ResourceItem(
        id = ScanManifest.resourceId("logical:$name"),
        path = "res/values/strings.xml",
        locale = null,
        name = name,
        kind = "STRING",
        value = value,
        translatable = true,
        formatted = null,
        quantity = null,
        hasMarkup = false
    )

    private fun sourceString(
        value: String = "Hello",
        confidence: String = "HIGH",
        classification: String = "TRANSLATABLE"
    ) = ScanManifest.SourceStringItem(
        id = ScanManifest.sourceStringId("classes.dex", 1, value, value),
        path = "classes.dex",
        line = 1,
        attribute = value,
        value = value,
        confidence = confidence,
        classification = classification,
        reason = "test"
    )

    private fun glossaryEntry(
        id: String = "g1",
        sourceTerm: String = "Dragon Sword",
        status: GlossaryEngine.Status = GlossaryEngine.Status.APPROVED,
        preserveAsIs: Boolean = false,
        caseSensitive: Boolean = false
    ) = GlossaryEngine.Entry(
        id = id,
        sourceLocale = "en",
        targetLocale = "tr",
        sourceTerm = sourceTerm,
        targetTerm = "Ejderha Kılıcı",
        status = status,
        preserveAsIs = preserveAsIs,
        caseSensitive = caseSensitive
    )

    private fun manifest(
        resources: List<ScanManifest.ResourceItem> = emptyList(),
        sources: List<ScanManifest.SourceStringItem> = emptyList()
    ) = ScanManifest(resources = resources, sourceStrings = sources)

    @Test
    fun lowConfidenceCandidate_isFlagged() {
        val flags = engine.flag(manifest(sources = listOf(sourceString(confidence = "LOW"))))

        assertEquals(1, flags.size)
        assertEquals(ReviewFlagEngine.FlagKind.LOW_CONFIDENCE, flags.single().kind)
    }

    @Test
    fun highConfidenceCandidate_isNotFlagged() {
        assertTrue(engine.flag(manifest(sources = listOf(sourceString()))).isEmpty())
    }

    @Test
    fun duplicateCandidate_isFlaggedAsAmbiguous() {
        val flags = engine.flag(
            manifest(sources = listOf(sourceString(classification = "DUPLICATE")))
        )

        assertEquals(1, flags.size)
        assertEquals(ReviewFlagEngine.FlagKind.AMBIGUOUS, flags.single().kind)
    }

    @Test
    fun approvedGlossaryTerm_isFlaggedAsLoreSensitive() {
        val flags = engine.flag(
            manifest(resources = listOf(resource())),
            glossary = listOf(glossaryEntry())
        )

        assertEquals(1, flags.size)
        assertEquals(ReviewFlagEngine.FlagKind.LORE_SENSITIVE, flags.single().kind)
        assertTrue(flags.single().reason.contains("Dragon Sword"))
    }

    @Test
    fun draftGlossaryTerm_withoutPreserveAsIs_isNotFlagged() {
        val flags = engine.flag(
            manifest(resources = listOf(resource())),
            glossary = listOf(glossaryEntry(status = GlossaryEngine.Status.DRAFT))
        )

        assertTrue(flags.isEmpty())
    }

    @Test
    fun preserveAsIsDraftTerm_isFlagged() {
        val flags = engine.flag(
            manifest(resources = listOf(resource())),
            glossary = listOf(
                glossaryEntry(status = GlossaryEngine.Status.DRAFT, preserveAsIs = true)
            )
        )

        assertEquals(1, flags.size)
        assertEquals(ReviewFlagEngine.FlagKind.LORE_SENSITIVE, flags.single().kind)
    }

    @Test
    fun caseSensitiveTerm_respectsCasing() {
        val entry = glossaryEntry(sourceTerm = "Dragon", caseSensitive = true)

        val lowerCaseHit = engine.flag(
            manifest(resources = listOf(resource(value = "the dragon returns"))),
            glossary = listOf(entry)
        )
        assertTrue(lowerCaseHit.isEmpty())

        val exactHit = engine.flag(
            manifest(resources = listOf(resource(value = "The Dragon returns"))),
            glossary = listOf(entry)
        )
        assertEquals(1, exactHit.size)
    }

    @Test
    fun loreLexiconToken_isFlagged() {
        val flags = engine.flag(
            manifest(resources = listOf(resource(value = "Summon Shadow Fey"))),
            loreLexicon = listOf("Shadow Fey")
        )

        assertEquals(1, flags.size)
        assertEquals(ReviewFlagEngine.FlagKind.LORE_SENSITIVE, flags.single().kind)
        assertTrue(flags.single().reason.contains("Shadow Fey"))
    }

    @Test
    fun loreLexicon_matchingIsCaseSensitive() {
        val flags = engine.flag(
            manifest(resources = listOf(resource(value = "summon shadow fey"))),
            loreLexicon = listOf("Shadow Fey")
        )

        assertTrue(flags.isEmpty())
    }

    @Test
    fun flags_areSortedByKindThenResourceId() {
        val flags = engine.flag(
            manifest(
                resources = listOf(resource(name = "b", value = "Dragon Sword")),
                sources = listOf(sourceString(confidence = "LOW"))
            ),
            glossary = listOf(glossaryEntry())
        )

        assertEquals(
            listOf(
                ReviewFlagEngine.FlagKind.LORE_SENSITIVE,
                ReviewFlagEngine.FlagKind.LOW_CONFIDENCE
            ),
            flags.map { it.kind }
        )
    }
}
