package com.revanss.app.analysis

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProjectMetadataRepositoryTest {
    private class FakeProjectMetadataDao : ProjectMetadataDao {
        var row: ProjectMetadataEntity? = null

        override suspend fun getById(id: Int): ProjectMetadataEntity? =
            row?.takeIf { it.id == id }

        override suspend fun upsert(entity: ProjectMetadataEntity) {
            row = entity
        }
    }

    private val dao = FakeProjectMetadataDao()
    private val repository = ProjectMetadataRepository(dao)

    @Test
    fun get_returnsDefaultsWhenEmpty() = runBlocking {
        assertEquals(ProjectMetadata(), repository.get())
    }

    @Test
    fun saveProjectName_trimsAndPersists() = runBlocking {
        repository.saveProjectName("  My Game  ")

        val metadata = repository.get()
        assertEquals("My Game", metadata.projectName)
        assertTrue(metadata.updatedAtEpochMillis > 0)
    }

    @Test
    fun confirmSourceLocale_canonicalizesAndPersists() = runBlocking {
        repository.confirmSourceLocale("tr_TR")

        val metadata = repository.get()
        assertEquals("tr-TR", metadata.sourceLocale)
        assertTrue(metadata.sourceLocaleConfirmed)
    }

    @Test
    fun canonicalSourceLocale_validatesWithoutWritingMetadata() = runBlocking {
        assertEquals("tr-TR", ProjectMetadataRepository.canonicalSourceLocale("tr_TR"))
        assertFalse(repository.get().sourceLocaleConfirmed)
    }

    @Test
    fun confirmSourceLocale_blankIsRejected() = runBlocking {
        try {
            repository.confirmSourceLocale("  ")
            fail("expected validation failure")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("Source locale is required"))
        }
        assertFalse(repository.get().sourceLocaleConfirmed)
    }

    @Test
    fun confirmSourceLocale_invalidTagIsRejected() = runBlocking {
        try {
            repository.confirmSourceLocale("!!!")
            fail("expected validation failure")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        assertFalse(repository.get().sourceLocaleConfirmed)
    }

    @Test
    fun recordScanSummary_preservesOtherFields() = runBlocking {
        repository.saveProjectName("Game")
        repository.confirmSourceLocale("en")
        repository.recordScanSummary("Selected APK: game.apk")

        val metadata = repository.get()
        assertEquals("Game", metadata.projectName)
        assertEquals("en", metadata.sourceLocale)
        assertTrue(metadata.sourceLocaleConfirmed)
        assertEquals("Selected APK: game.apk", metadata.lastScanSummary)
    }
}
