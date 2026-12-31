package com.revanss.app.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Local persistence boundary for glossary entries. Validates before every write. */
class GlossaryRepository(
    private val dao: GlossaryDao,
    private val engine: GlossaryEngine = GlossaryEngine()
) {
    suspend fun add(entry: GlossaryEngine.Entry) {
        requireValid(listOf(entry))
        dao.insert(GlossaryEntityMapper.fromEntry(entry))
    }

    suspend fun list(sourceLocale: String, targetLocale: String): List<GlossaryEngine.Entry> =
        dao.getLocalePair(canonicalLocale(sourceLocale), canonicalLocale(targetLocale))
            .map(GlossaryEntityMapper::toEntry)

    suspend fun setStatus(id: String, status: GlossaryEngine.Status): Boolean {
        val updated = dao.updateStatus(id, status.name)
        return updated == 1
    }

    suspend fun remove(id: String): Boolean = dao.deleteById(id) == 1

    suspend fun count(): Int = dao.count()

    private suspend fun requireValid(entries: List<GlossaryEngine.Entry>) {
        val errors = withContext(Dispatchers.Default) {
            engine.validate(entries).filter { it.severity == GlossaryEngine.Severity.ERROR }
        }
        require(errors.isEmpty()) {
            errors.joinToString("; ") { "${it.code}: ${it.message}" }
        }
    }

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()
}
