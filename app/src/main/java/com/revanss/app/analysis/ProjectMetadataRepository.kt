package com.revanss.app.analysis

import java.util.Locale

/** Local persistence boundary for project metadata. All data stays on device. */
class ProjectMetadataRepository(private val dao: ProjectMetadataDao) {
    suspend fun get(): ProjectMetadata =
        dao.getById(ProjectMetadataEntity.SINGLETON_ID)?.let(ProjectMetadataEntityMapper::toMetadata)
            ?: ProjectMetadata()

    suspend fun saveProjectName(name: String) {
        update { it.copy(projectName = name.trim()) }
    }

    suspend fun confirmSourceLocale(locale: String) {
        require(locale.isNotBlank()) { "Source locale is required." }
        val tag = canonicalLocale(locale)
        require(tag != "und") { "Invalid source locale tag: $locale." }
        update { it.copy(sourceLocale = tag, sourceLocaleConfirmed = true) }
    }

    suspend fun recordScanSummary(summary: String) {
        update { it.copy(lastScanSummary = summary) }
    }

    private suspend fun update(transform: (ProjectMetadata) -> ProjectMetadata) {
        val updated = transform(get()).copy(updatedAtEpochMillis = System.currentTimeMillis())
        requireValid(updated)
        dao.upsert(ProjectMetadataEntityMapper.fromMetadata(updated))
    }

    private fun requireValid(metadata: ProjectMetadata) {
        require(!metadata.sourceLocaleConfirmed || metadata.sourceLocale.isNotBlank()) {
            "A confirmed source locale requires a locale tag."
        }
    }

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()
}
