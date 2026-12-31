package com.revanss.app.analysis

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationProviderTest {
    @Test
    fun dryRunRequiresHumanReview() = runBlocking {
        val provider = DryRunTranslationProvider()
        val result = provider.translate(
            TranslationProvider.Request("Hello", "en", "tr", resourceId = "greeting")
        )
        assertTrue(result.requiresHumanReview)
        assertEquals("dry-run", result.providerId)
        assertEquals("Hello", result.translatedText)
    }

    @Test
    fun dryRunRejectsBlankSource() = runBlocking {
        val provider = DryRunTranslationProvider()
        val failure = runCatching {
            provider.translate(TranslationProvider.Request("  ", "en", "tr"))
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun providerResultBecomesReviewableDraft() = runBlocking {
        val provider = DryRunTranslationProvider()
        val request = TranslationProvider.Request("Hello", "en", "tr", resourceId = "greeting", contextKey = "main")
        val result = provider.translate(request)
        val segment = result.toDraftSegment(request, id = "draft-1")
        assertEquals(TranslationMemoryEngine.Status.DRAFT, segment.status)
        assertEquals("Hello", segment.sourceText)
        assertEquals("Hello", segment.targetText)
        assertEquals("greeting", segment.resourceId)
        assertEquals("main", segment.contextKey)
        assertTrue(segment.provenance.startsWith("PROVIDER:dry-run"))
        assertTrue(segment.requiresHumanReview())
    }

    private fun TranslationMemoryEngine.Segment.requiresHumanReview(): Boolean = status == TranslationMemoryEngine.Status.DRAFT
}
