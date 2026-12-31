package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class TranslationMemoryEngineTest {
    private val engine = TranslationMemoryEngine()

    @Test fun ranksContextExactBeforeExactText() {
        val context = segment(id = "context", resourceId = "menu.start", contextKey = "main-menu")
        val other = segment(id = "other", resourceId = "quest.start", contextKey = "quest")
        val matches = engine.findMatches(query(resourceId = "menu.start", contextKey = "main-menu"), listOf(other, context))
        assertEquals(listOf("context", "other"), matches.map { it.segment.id })
        assertEquals(TranslationMemoryEngine.MatchTier.CONTEXT_EXACT, matches.first().tier)
        assertTrue(matches.first().safePrefill)
        assertTrue(matches.all { it.requiresHumanReview })
    }

    @Test
    fun pluralMatchesNeverCrossQuantityCategories() {
        val one = segment(
            id = "plural-one",
            sourceText = "You have many gem",
            targetText = "Çok mücevherin var",
            resourceId = "res-gems",
            contextKey = "PLURAL:gems:one",
            resourceKind = "PLURAL"
        )
        val other = segment(
            id = "plural-other",
            sourceText = "You have many gems",
            targetText = "Çok sayıda mücevherin var",
            resourceId = "res-gems",
            contextKey = "PLURAL:gems:other",
            resourceKind = "PLURAL"
        )
        val query = TranslationMemoryEngine.Query(
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = "You have many gems",
            resourceId = "res-gems",
            contextKey = "PLURAL:gems:other",
            resourceKind = "PLURAL"
        )
        val matches = engine.findMatches(query, listOf(one, other))
        assertEquals(listOf("plural-other"), matches.map { it.segment.id })
    }

    @Test fun exactTextFromDifferentContextIsSuggestionOnly() {
        val match = engine.findMatches(query(), listOf(segment(resourceId = "screen-b", contextKey = "screen-b"))).single()
        assertEquals(TranslationMemoryEngine.MatchTier.EXACT, match.tier)
        assertFalse(match.safePrefill)
        assertTrue(match.requiresHumanReview)
    }

    @Test fun returnsDeterministicFuzzySuggestionsWithoutAutoApplying() {
        val candidate = segment(sourceText = "Open the inventory", id = "fuzzy")
        val first = engine.findMatches(query(sourceText = "Open inventory"), listOf(candidate))
        val second = engine.findMatches(query(sourceText = "Open inventory"), listOf(candidate))
        assertEquals(first, second)
        assertEquals(TranslationMemoryEngine.MatchTier.FUZZY, first.single().tier)
        assertFalse(first.single().safePrefill)
        assertTrue(first.single().requiresHumanReview)
        assertTrue(first.single().score in 55..99)
    }

    @Test fun excludesUnreviewedRejectedAndSupersededSegments() {
        val segments = listOf(
            segment(id = "draft", status = TranslationMemoryEngine.Status.DRAFT),
            segment(id = "rejected", status = TranslationMemoryEngine.Status.REJECTED),
            segment(id = "old", status = TranslationMemoryEngine.Status.SUPERSEDED)
        )
        assertTrue(engine.findMatches(query(), segments).isEmpty())
    }

    @Test fun excludesDifferentPlaceholderAndMarkupSignatures() {
        val segments = listOf(segment(id = "placeholder", placeholderSignature = "%1${'$'}d"),
            segment(id = "markup", markupSignature = "b,i"))
        assertTrue(engine.findMatches(query(placeholderSignature = "%s", markupSignature = "b"), segments).isEmpty())
    }

    @Test fun excludesLocaleResourceKindAndGlossaryVersionMismatches() {
        val segments = listOf(segment(id = "locale", targetLocale = "az"),
            segment(id = "kind", resourceKind = "PLURAL"), segment(id = "glossary", glossaryVersion = 2))
        assertTrue(engine.findMatches(query(glossaryVersion = 3), segments).isEmpty())
    }

    @Test fun canonicalizesUnicodeAndLineEndingsButPreservesInternalSpacing() {
        val composed = segment(sourceText = "Café\nmenu")
        val decomposed = "Cafe\u0301\r\nmenu"
        assertEquals(TranslationMemoryEngine.MatchTier.CONTEXT_EXACT,
            engine.findMatches(query(sourceText = decomposed), listOf(composed)).single().tier)
        val spacingDifference = engine.findMatches(query(sourceText = "Café  menu"),
            listOf(segment(sourceText = "Café menu"))).single()
        assertEquals(TranslationMemoryEngine.MatchTier.FUZZY, spacingDifference.tier)
    }

    @Test fun sourceEditDowngradesExactMatchToFuzzySuggestion() {
        val previous = segment(sourceText = "Open inventory")
        val matches = engine.findMatches(query(sourceText = "Open the inventory"), listOf(previous))
        assertEquals(TranslationMemoryEngine.MatchTier.FUZZY, matches.single().tier)
    }

    @Test fun boundsFuzzyLengthAndCandidateCount() {
        val longSource = "a".repeat(TranslationMemoryEngine.MAX_FUZZY_CODE_POINTS + 1)
        assertTrue(engine.findMatches(query(sourceText = longSource + "b"), listOf(segment(sourceText = longSource))).isEmpty())
        val many = (1..10).map { segment(id = "id-$it") }
        assertEquals(3, engine.findMatches(query(), many, limit = 3).size)
    }

    @Test fun repeatedExactSourceIsClassifiedAsRepetitionWithoutPrefill() {
        val first = segment(id = "first", sourceText = "Start", targetText = "Başlat")
        val second = segment(id = "second", sourceText = "Start", targetText = "Devam")
        val matches = engine.findMatches(query(sourceText = "Start", resourceId = "", contextKey = ""), listOf(first, second))
        assertEquals(2, matches.size)
        assertTrue(matches.all { it.tier == TranslationMemoryEngine.MatchTier.REPETITION })
        assertTrue(matches.all { !it.safePrefill })
    }

    @Test fun singleExactSourceStaysExact() {
        val single = segment(id = "single", sourceText = "Start", targetText = "Başlat")
        val matches = engine.findMatches(query(sourceText = "Start", resourceId = "", contextKey = ""), listOf(single))
        assertEquals(1, matches.size)
        assertEquals(TranslationMemoryEngine.MatchTier.EXACT, matches.single().tier)
    }

    @Test fun contextExactWinsOverRepetition() {
        val contextual = segment(id = "ctx", sourceText = "Start", targetText = "Başlat",
            resourceId = "menu.start", contextKey = "main-menu")
        val other = segment(id = "other", sourceText = "Start", targetText = "Devam")
        val matches = engine.findMatches(
            query(sourceText = "Start", resourceId = "menu.start", contextKey = "main-menu"),
            listOf(contextual, other)
        )
        assertEquals(TranslationMemoryEngine.MatchTier.CONTEXT_EXACT, matches.first().tier)
        assertTrue(matches.first().safePrefill)
        assertEquals(TranslationMemoryEngine.MatchTier.REPETITION, matches.last().tier)
    }

    @Test fun fingerprintsAreStableAndChangeWithSourceOrLocale() {
        val original = TranslationMemoryEngine.fingerprint("en", "Hello\r\nworld")
        assertEquals(original, TranslationMemoryEngine.fingerprint("en", "Hello\nworld"))
        assertNotEquals(original, TranslationMemoryEngine.fingerprint("en", "Hello world"))
        assertNotEquals(original, TranslationMemoryEngine.fingerprint("tr", "Hello\nworld"))
    }

    @Test fun fingerprintSeparatesLocaleAndTextWithNullCharacter() {
        val canonical = "Hello world"
        fun sha256(input: String): String = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals(sha256("en\u0000$canonical"), TranslationMemoryEngine.fingerprint("en", canonical))
        assertNotEquals(sha256("en\\u0000$canonical"), TranslationMemoryEngine.fingerprint("en", canonical))
    }

    @Test fun validatesDuplicateIdsAndInvalidApprovedRecords() {
        val findings = engine.validate(listOf(segment(id = "duplicate"),
            segment(id = "duplicate", targetText = ""), segment(id = "", sourceLocale = "und"),
            segment(id = "bad-version", glossaryVersion = 0)))
        assertTrue(findings.any { it.code == "TM_DUPLICATE_ID" })
        assertTrue(findings.any { it.code == "TM_APPROVED_MISSING_TARGET" })
        assertTrue(findings.any { it.code == "TM_INVALID_LOCALE_PAIR" })
        assertTrue(findings.any { it.code == "TM_INVALID_GLOSSARY_VERSION" })
    }

    @Test fun blankFiltersMatchAllResourceKindsAndSignatures() {
        val candidate = segment(
            id = "plural",
            resourceKind = "PLURAL",
            contextKey = "PLURAL:gems:other",
            placeholderSignature = "%d",
            markupSignature = "b"
        )
        val wildQuery = query().copy(
            resourceKind = "",
            placeholderSignature = "",
            markupSignature = ""
        )

        assertEquals(
            listOf("plural"),
            engine.findMatches(wildQuery, listOf(candidate)).map { it.segment.id }
        )
    }

    @Test fun approvedTargetMustPreservePlaceholdersAndMarkup() {
        val valid = segment(
            sourceText = "Hello %s <b>player</b>",
            targetText = "Merhaba %s <b>oyuncu</b>",
            placeholderSignature = "%s",
            markupSignature = "b"
        )
        assertTrue(engine.validate(listOf(valid)).none {
            it.code == "TM_APPROVED_PLACEHOLDER_MISMATCH" || it.code == "TM_APPROVED_MARKUP_MISMATCH"
        })

        val findings = engine.validate(listOf(valid.copy(targetText = "Merhaba <i>oyuncu</i>")))
        assertTrue(findings.any { it.code == "TM_APPROVED_PLACEHOLDER_MISMATCH" })
        assertTrue(findings.any { it.code == "TM_APPROVED_MARKUP_MISMATCH" })
    }

    @Test fun markupSignaturesIncludeSelfClosingTags() {
        assertEquals("br", TranslationMemoryEngine.markupSignature("first<br/>second"))
        assertEquals("b/br", TranslationMemoryEngine.markupSignature("<b>first<br/>second</b>"))
    }

    @Test fun rejectsInvalidQueryLimits() {
        assertTrue(runCatching { engine.findMatches(query(), emptyList(), limit = 201) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { engine.findMatches(query(), emptyList(), minimumFuzzyScore = 101) }.exceptionOrNull() is IllegalArgumentException)
    }

    private fun query(sourceText: String = "Open inventory", resourceId: String = "inventory",
        contextKey: String = "inventory-screen", placeholderSignature: String = "",
        markupSignature: String = "", glossaryVersion: Int? = 1) =
        TranslationMemoryEngine.Query("en", "tr", sourceText, resourceId, contextKey,
            placeholderSignature = placeholderSignature, markupSignature = markupSignature,
            glossaryVersion = glossaryVersion)

    private fun segment(id: String = "tm-1", sourceLocale: String = "en", targetLocale: String = "tr",
        sourceText: String = "Open inventory", targetText: String = "Envanteri aç",
        resourceId: String = "inventory", contextKey: String = "inventory-screen",
        resourceKind: String = "STRING", placeholderSignature: String = "", markupSignature: String = "",
        glossaryVersion: Int? = 1, status: TranslationMemoryEngine.Status = TranslationMemoryEngine.Status.APPROVED) =
        TranslationMemoryEngine.Segment(id, sourceLocale, targetLocale, sourceText, targetText,
            resourceId, contextKey, resourceKind, placeholderSignature, markupSignature,
            glossaryVersion, status)
}
