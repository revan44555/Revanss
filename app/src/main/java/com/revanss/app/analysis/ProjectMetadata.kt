package com.revanss.app.analysis

/** Local-only project metadata; never leaves the device. */
data class ProjectMetadata(
    val projectName: String = "",
    val sourceLocale: String = "",
    val sourceLocaleConfirmed: Boolean = false,
    val lastScanSummary: String = "",
    val updatedAtEpochMillis: Long = 0
)
