package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TranslationMemoryEntityMapperTest {
    @Test
    fun roundTripPreservesSegmentMetadataAndReviewState() {
        val original = TranslationMemoryEngine.Segment(
            id = "segment-1",
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = "Hello\r\nworld",
            targetText = "Merhaba\ndünya",
            resourceId = "welcome",
            contextKey = "main-menu",
            resourceKind = "STRING",
            placeholderSignature = "%s",
            markupSignature = "b,i",
            glossaryVersion = 4,
            status = TranslationMemoryEngine.Status.APPROVED,
            provenance = "MANUAL_REVIEW",
            updatedAtEpochMillis = 1234L
        )
        val restored = TranslationMemoryEntityMapper.toSegment(
            TranslationMemoryEntityMapper.fromSegment(original)
        )
        assertEquals(original, restored)
    }

    @Test
    fun canonicalizesLocaleTagsForIndexedDatabaseQueries() {
        val segment = TranslationMemoryEngine.Segment(
            id = "locale-normalization", sourceLocale = "en_us", targetLocale = "tr_tr",
            sourceText = "Hello", targetText = "Merhaba"
        )
        val entity = TranslationMemoryEntityMapper.fromSegment(segment)
        assertEquals("en-US", entity.sourceLocale)
        assertEquals("tr-TR", entity.targetLocale)
    }

    @Test
    fun recalculatesSourceFingerprintWhenPersisting() {
        val segment = TranslationMemoryEngine.Segment(
            id = "segment-2", sourceLocale = "en", targetLocale = "tr",
            sourceText = "Changed", targetText = "Dəyişdi", sourceHash = "stale"
        )
        val entity = TranslationMemoryEntityMapper.fromSegment(segment)
        assertNotEquals("stale", entity.sourceHash)
        assertEquals(
            TranslationMemoryEngine.fingerprint("en", "Changed"),
            entity.sourceHash
        )
    }

    @Test
    fun unknownPersistedStatusFallsBackToDraft() {
        val entity = TranslationMemoryEntityMapper.fromSegment(
            TranslationMemoryEngine.Segment(
                id = "segment-3", sourceLocale = "en", targetLocale = "tr",
                sourceText = "Play", targetText = "Oyna"
            )
        ).copy(status = "FUTURE_STATUS")
        assertEquals(
            TranslationMemoryEngine.Status.DRAFT,
            TranslationMemoryEntityMapper.toSegment(entity).status
        )
    }
}
