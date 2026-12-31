package com.revanss.app.analysis

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GlossaryRepositoryTest {
    private class FakeGlossaryDao : GlossaryDao {
        val rows = linkedMapOf<String, GlossaryEntity>()

        override suspend fun insert(entry: GlossaryEntity) {
            if (rows.containsKey(entry.id)) error("duplicate id ${entry.id}")
            rows[entry.id] = entry
        }

        override suspend fun getLocalePair(
            sourceLocale: String,
            targetLocale: String
        ): List<GlossaryEntity> = rows.values.filter {
            it.sourceLocale == sourceLocale && it.targetLocale == targetLocale
        }.sortedBy { it.id }

        override suspend fun updateStatus(id: String, status: String): Int {
            val existing = rows[id] ?: return 0
            rows[id] = existing.copy(status = status)
            return 1
        }

        override suspend fun deleteById(id: String): Int =
            if (rows.remove(id) != null) 1 else 0

        override suspend fun count(): Int = rows.size
    }

    private val dao = FakeGlossaryDao()
    private val repository = GlossaryRepository(dao)

    private fun entry(
        id: String = "g1",
        sourceTerm: String = "dosya",
        targetTerm: String = "file",
        forbiddenVariants: List<String> = listOf("File", "files")
    ) = GlossaryEngine.Entry(
        id = id,
        sourceLocale = "tr",
        targetLocale = "en",
        sourceTerm = sourceTerm,
        targetTerm = targetTerm,
        forbiddenVariants = forbiddenVariants
    )

    @Test
    fun addAndList_roundTripPreservesForbiddenVariants() = runBlocking {
        val tricky = listOf("plain", "line\nbreak", "back\\slash", "mixed\\nnot-newline")
        repository.add(entry(forbiddenVariants = tricky))

        val listed = repository.list("tr", "en")

        assertEquals(1, listed.size)
        assertEquals(tricky, listed.single().forbiddenVariants)
        assertEquals(1, repository.count())
    }

    @Test
    fun add_blankSourceTerm_isRejected() = runBlocking {
        try {
            repository.add(entry(sourceTerm = "  "))
            fail("expected validation failure")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("GLOSSARY_MISSING_SOURCE_TERM"))
        }
        assertEquals(0, repository.count())
    }

    @Test
    fun add_duplicateId_isRejected() = runBlocking {
        repository.add(entry(id = "dup"))
        try {
            repository.add(entry(id = "dup"))
            fail("expected duplicate id failure")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("duplicate id"))
        }
        assertEquals(1, repository.count())
    }

    @Test
    fun setStatus_andRemove_updateSingleRow() = runBlocking {
        repository.add(entry(id = "s1"))
        repository.add(entry(id = "s2"))

        assertTrue(repository.setStatus("s1", GlossaryEngine.Status.APPROVED))
        assertFalse(repository.setStatus("missing", GlossaryEngine.Status.APPROVED))

        val approved = repository.list("tr", "en").single { it.id == "s1" }
        assertEquals(GlossaryEngine.Status.APPROVED, approved.status)

        assertTrue(repository.remove("s1"))
        assertFalse(repository.remove("s1"))
        assertEquals(1, repository.count())
    }

    @Test
    fun list_canonicalizesLocaleTags() = runBlocking {
        repository.add(entry().copy(sourceLocale = "tr-TR", targetLocale = "en-US"))

        assertEquals(1, repository.list("tr_TR", "en_US").size)
        assertEquals(1, repository.list("tr-TR", "en-US").size)
        assertEquals(0, repository.list("tr", "en").size)
        assertEquals(0, repository.list("de", "en").size)
    }
}
