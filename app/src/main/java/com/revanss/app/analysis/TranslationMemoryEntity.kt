package com.revanss.app.analysis

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "translation_memory_segments",
    indices = [
        Index(value = ["sourceLocale", "targetLocale", "status"]),
        Index(value = ["sourceHash"]),
        Index(value = ["resourceId", "contextKey"])
    ]
)
data class TranslationMemoryEntity(
    @PrimaryKey val id: String,
    val sourceLocale: String,
    val targetLocale: String,
    val sourceText: String,
    val targetText: String,
    val resourceId: String,
    val contextKey: String,
    val resourceKind: String,
    val placeholderSignature: String,
    val markupSignature: String,
    val glossaryVersion: Int?,
    val status: String,
    val sourceHash: String,
    val provenance: String,
    val updatedAtEpochMillis: Long
)

/** Explicit mapping keeps the Room schema independent from the retrieval engine model. */
internal object TranslationMemoryEntityMapper {
    private fun canonicalLocale(value: String): String =
        java.util.Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()

    fun fromSegment(segment: TranslationMemoryEngine.Segment): TranslationMemoryEntity =
        TranslationMemoryEntity(
            id = segment.id,
            sourceLocale = canonicalLocale(segment.sourceLocale),
            targetLocale = canonicalLocale(segment.targetLocale),
            sourceText = segment.sourceText,
            targetText = segment.targetText,
            resourceId = segment.resourceId,
            contextKey = segment.contextKey,
            resourceKind = segment.resourceKind,
            placeholderSignature = segment.placeholderSignature,
            markupSignature = segment.markupSignature,
            glossaryVersion = segment.glossaryVersion,
            status = segment.status.name,
            sourceHash = TranslationMemoryEngine.fingerprint(segment.sourceLocale, segment.sourceText),
            provenance = segment.provenance,
            updatedAtEpochMillis = segment.updatedAtEpochMillis
        )

    fun toSegment(entity: TranslationMemoryEntity): TranslationMemoryEngine.Segment =
        TranslationMemoryEngine.Segment(
            id = entity.id,
            sourceLocale = entity.sourceLocale,
            targetLocale = entity.targetLocale,
            sourceText = entity.sourceText,
            targetText = entity.targetText,
            resourceId = entity.resourceId,
            contextKey = entity.contextKey,
            resourceKind = entity.resourceKind,
            placeholderSignature = entity.placeholderSignature,
            markupSignature = entity.markupSignature,
            glossaryVersion = entity.glossaryVersion,
            status = runCatching { TranslationMemoryEngine.Status.valueOf(entity.status) }
                .getOrDefault(TranslationMemoryEngine.Status.DRAFT),
            sourceHash = entity.sourceHash,
            provenance = entity.provenance,
            updatedAtEpochMillis = entity.updatedAtEpochMillis
        )
}
