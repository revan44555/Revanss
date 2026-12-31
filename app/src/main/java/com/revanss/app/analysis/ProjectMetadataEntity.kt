package com.revanss.app.analysis

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "project_metadata")
data class ProjectMetadataEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val projectName: String,
    val sourceLocale: String,
    val sourceLocaleConfirmed: Boolean,
    val lastScanSummary: String,
    val updatedAtEpochMillis: Long
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

internal object ProjectMetadataEntityMapper {
    fun fromMetadata(metadata: ProjectMetadata) = ProjectMetadataEntity(
        id = ProjectMetadataEntity.SINGLETON_ID,
        projectName = metadata.projectName,
        sourceLocale = metadata.sourceLocale,
        sourceLocaleConfirmed = metadata.sourceLocaleConfirmed,
        lastScanSummary = metadata.lastScanSummary,
        updatedAtEpochMillis = metadata.updatedAtEpochMillis
    )

    fun toMetadata(entity: ProjectMetadataEntity) = ProjectMetadata(
        projectName = entity.projectName,
        sourceLocale = entity.sourceLocale,
        sourceLocaleConfirmed = entity.sourceLocaleConfirmed,
        lastScanSummary = entity.lastScanSummary,
        updatedAtEpochMillis = entity.updatedAtEpochMillis
    )
}
