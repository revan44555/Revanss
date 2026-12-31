package com.revanss.app.analysis

/**
 * Phase 6 worker hand-off contract for the reviewed Turkish patch. The app
 * exports the patch files through the document picker; the owner places them
 * in the project repository and the isolated build worker validates and
 * builds. Validation is deterministic and fail-closed.
 */
data class PatchBundleFile(val name: String, val content: String)

data class PatchBundle(
    val sourceLocale: String,
    val targetLocale: String = "tr",
    val files: List<PatchBundleFile> = emptyList(),
    val schemaVersion: Int = SCHEMA_VERSION
) {
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        if (schemaVersion != SCHEMA_VERSION) {
            errors += "Unsupported patch bundle schema version: $schemaVersion."
        }
        if (sourceLocale.isBlank()) {
            errors += "Source locale is required."
        }
        if (targetLocale.isBlank() || sourceLocale.equals(targetLocale, ignoreCase = true)) {
            errors += "Target locale must differ from the source locale."
        }
        val seen = hashSetOf<String>()
        var totalBytes = 0
        files.forEach { file ->
            if (file.name !in ALLOWED_FILE_NAMES) {
                errors += "Disallowed patch file name: ${file.name}."
            }
            if (!seen.add(file.name)) {
                errors += "Duplicate patch file name: ${file.name}."
            }
            val size = file.content.toByteArray(Charsets.UTF_8).size
            if (size > MAX_FILE_BYTES) {
                errors += "Patch file ${file.name} exceeds the ${MAX_FILE_BYTES}-byte limit."
            }
            totalBytes += size
        }
        if (totalBytes > MAX_TOTAL_BYTES) {
            errors += "Patch bundle exceeds the ${MAX_TOTAL_BYTES}-byte total limit."
        }
        validateMetadata(errors)
        return errors
    }

    /** Cross-checks the exported patch metadata against the bundle locale pair. */
    private fun validateMetadata(errors: MutableList<String>) {
        val metadata = files.firstOrNull { it.name == METADATA_FILE_NAME } ?: return
        val root = MinimalJson.parseOrNull(metadata.content) as? Map<*, *>
            ?: run {
                errors += "Patch metadata is not valid JSON."
                return
            }
        val metadataLocale = root["sourceLocale"] as? String
        if (metadataLocale != null && metadataLocale != sourceLocale) {
            errors += "Patch metadata source locale '$metadataLocale' does not match bundle source locale '$sourceLocale'."
        }
    }

    fun toJson(): String = buildString {
        append("{\"schemaVersion\":").append(schemaVersion)
        append(",\"sourceLocale\":").append(MinimalJson.quote(sourceLocale))
        append(",\"targetLocale\":").append(MinimalJson.quote(targetLocale))
        append(",\"files\":[")
        files.forEachIndexed { index, file ->
            if (index > 0) append(",")
            append("{\"name\":").append(MinimalJson.quote(file.name))
            append(",\"content\":").append(MinimalJson.quote(file.content))
            append("}")
        }
        append("]}")
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val METADATA_FILE_NAME = "revanss-patch-metadata.json"
        val ALLOWED_FILE_NAMES = setOf(
            "revanss-values-tr.xml",
            "locale_config.xml",
            METADATA_FILE_NAME,
            "revanss-values-tr-backup.xml"
        )
        const val MAX_FILE_BYTES = 10 * 1024 * 1024
        const val MAX_TOTAL_BYTES = 50 * 1024 * 1024

        /** Parses a bundle document and fails closed on any validation error. */
        fun fromJson(json: String): PatchBundle {
            val root = MinimalJson.parseOrNull(json) as? Map<*, *>
                ?: throw IllegalArgumentException("Patch bundle is not valid JSON.")
            val files = (root["files"] as? List<*>).orEmpty().map { item ->
                val map = item as? Map<*, *> ?: throw IllegalArgumentException("Invalid patch file entry.")
                PatchBundleFile(
                    name = map["name"] as? String ?: throw IllegalArgumentException("Patch file name is required."),
                    content = map["content"] as? String ?: ""
                )
            }
            val bundle = PatchBundle(
                schemaVersion = (root["schemaVersion"] as? Number)?.toInt() ?: SCHEMA_VERSION,
                sourceLocale = root["sourceLocale"] as? String ?: "",
                targetLocale = root["targetLocale"] as? String ?: "tr",
                files = files
            )
            val errors = bundle.validate()
            require(errors.isEmpty()) { errors.joinToString("; ") }
            return bundle
        }
    }
}
