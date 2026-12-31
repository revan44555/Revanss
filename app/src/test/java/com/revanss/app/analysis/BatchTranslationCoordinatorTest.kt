package com.revanss.app.analysis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BatchTranslationCoordinatorTest {
    private class FakeProvider(
        override val providerId: String = "fake",
        private val failuresBeforeSuccess: Int = 0,
        private val alwaysFailsOn: Set<String> = emptySet()
    ) : TranslationProvider {
        var calls = 0

        override suspend fun translate(request: TranslationProvider.Request): TranslationProvider.Result {
            calls++
            if (request.sourceText in alwaysFailsOn) error("boom ${request.sourceText}")
            if (calls <= failuresBeforeSuccess) error("flaky failure")
            return TranslationProvider.Result(
                translatedText = "T:${request.sourceText}",
                providerId = providerId
            )
        }
    }

    private class CancellingProvider : TranslationProvider {
        override val providerId: String = "cancel"

        override suspend fun translate(request: TranslationProvider.Request): TranslationProvider.Result =
            throw CancellationException("cancelled")
    }

    private fun request(text: String = "Hello") = TranslationProvider.Request(
        sourceText = text,
        sourceLocale = "en",
        targetLocale = "tr",
        resourceId = "res-1"
    )

    @Test
    fun successfulResult_isCachedAndReused() = runBlocking {
        val provider = FakeProvider()
        val coordinator = BatchTranslationCoordinator(provider)

        val first = coordinator.translateBatch(listOf(request()))
        val second = coordinator.translateBatch(listOf(request()))

        assertEquals(1, first.single().attempts)
        assertEquals(0, second.single().attempts)
        assertEquals(1, provider.calls)
        assertEquals(first.single().segmentId, second.single().segmentId)
        assertEquals("T:Hello", second.single().result?.translatedText)
    }

    @Test
    fun segmentIds_areStableAcrossCoordinators() = runBlocking {
        val first = BatchTranslationCoordinator(FakeProvider(providerId = "same"))
        val second = BatchTranslationCoordinator(FakeProvider(providerId = "same"))

        val firstId = first.translateBatch(listOf(request("Stable"))).single().segmentId
        val secondId = second.translateBatch(listOf(request("Stable"))).single().segmentId
        val otherId = first.translateBatch(listOf(request("Changed"))).single().segmentId

        assertEquals(firstId, secondId)
        assertNotEquals(firstId, otherId)
        assertTrue(firstId.startsWith("seg-"))
    }

    @Test
    fun segmentIds_differPerResourceForSameText() = runBlocking {
        val coordinator = BatchTranslationCoordinator(FakeProvider())

        val first = coordinator.translateBatch(
            listOf(request("Same").let { it.copy(resourceId = "res-a") })
        ).single()
        val second = coordinator.translateBatch(
            listOf(request("Same").let { it.copy(resourceId = "res-b") })
        ).single()

        assertNotEquals(first.segmentId, second.segmentId)
    }

    @Test
    fun transientFailures_areRetriedUntilSuccess() = runBlocking {
        val provider = FakeProvider(failuresBeforeSuccess = 2)
        val coordinator = BatchTranslationCoordinator(provider, maxAttempts = 3)

        val result = coordinator.translateBatch(listOf(request())).single()

        assertEquals(BatchTranslationCoordinator.Outcome.SUCCESS, result.outcome)
        assertEquals(3, result.attempts)
        assertEquals(3, provider.calls)
    }

    @Test
    fun permanentFailure_doesNotAbortBatch() = runBlocking {
        val provider = FakeProvider(alwaysFailsOn = setOf("bad"))
        val coordinator = BatchTranslationCoordinator(provider, maxAttempts = 2)

        val results = coordinator.translateBatch(listOf(request("bad"), request("good")))

        assertEquals(BatchTranslationCoordinator.Outcome.FAILED, results[0].outcome)
        assertEquals(2, results[0].attempts)
        assertEquals("boom bad", results[0].error)
        assertNull(results[0].result)
        assertEquals(BatchTranslationCoordinator.Outcome.SUCCESS, results[1].outcome)
    }

    @Test
    fun blankSource_failsFastWithoutProviderCall() = runBlocking {
        val provider = FakeProvider()
        val coordinator = BatchTranslationCoordinator(provider)

        val result = coordinator.translateBatch(listOf(request("  "))).single()

        assertEquals(BatchTranslationCoordinator.Outcome.FAILED, result.outcome)
        assertEquals(0, result.attempts)
        assertEquals(0, provider.calls)
    }

    @Test
    fun cacheIsScopedToProvider() = runBlocking {
        val cache = BatchTranslationCoordinator.InMemoryTranslationCache()
        val providerA = FakeProvider(providerId = "a")
        val providerB = FakeProvider(providerId = "b")
        BatchTranslationCoordinator(providerA, cache).translateBatch(listOf(request()))

        val resultB = BatchTranslationCoordinator(providerB, cache)
            .translateBatch(listOf(request())).single()

        assertEquals(1, resultB.attempts)
        assertEquals("b", resultB.result?.providerId)
        assertEquals(1, providerB.calls)
    }

    @Test
    fun draftSegment_keepsStableIdAndReviewState() = runBlocking {
        val coordinator = BatchTranslationCoordinator(FakeProvider())

        val result = coordinator.translateBatch(listOf(request())).single()
        val draft = result.draftSegment

        assertEquals(result.segmentId, draft?.id)
        assertEquals(TranslationMemoryEngine.Status.DRAFT, draft?.status)
        assertEquals("PROVIDER:fake", draft?.provenance)
        assertEquals("T:Hello", draft?.targetText)
    }

    @Test
    fun cancellation_propagatesInsteadOfRetrying() {
        val coordinator = BatchTranslationCoordinator(CancellingProvider())

        try {
            runBlocking { coordinator.translateBatch(listOf(request())) }
            fail("expected cancellation")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }
}
