package com.revanss.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.revanss.app.analysis.ProjectZipInspector
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private lateinit var selectedProjectText: TextView
    private lateinit var scanSummaryText: TextView
    private lateinit var exportManifestButton: Button
    private var latestManifestJson: String? = null
    private var pendingManifestJson: String? = null
    private var scanGeneration = 0

    private val manifestExporter = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingManifestJson
        pendingManifestJson = null
        if (uri != null && json != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(json)
                } ?: error("The selected destination could not be opened.")
            }.onSuccess {
                scanSummaryText.append("\n")
                scanSummaryText.append(getString(R.string.manifest_exported))
            }.onFailure { error ->
                scanSummaryText.append("\n")
                scanSummaryText.append(
                    getString(R.string.manifest_export_failed, error.message ?: getString(R.string.unknown_error))
                )
            }
        }
    }

    private val projectPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val currentGeneration = ++scanGeneration
        if (uri == null) {
            latestManifestJson = null
            exportManifestButton.isEnabled = false
            selectedProjectText.text = getString(R.string.no_project_selected)
            scanSummaryText.text = ""
            return@registerForActivityResult
        }

        latestManifestJson = null
        exportManifestButton.isEnabled = false
        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        selectedProjectText.text = getString(R.string.project_selected, name)
        scanSummaryText.text = getString(R.string.scan_in_progress)

        thread(name = "revanss-zip-inspector") {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { ProjectZipInspector().inspect(it) }
                    ?: error("The selected document could not be opened.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || currentGeneration != scanGeneration) return@runOnUiThread
                result.onSuccess { report ->
                    latestManifestJson = report.scanManifest.toJson()
                    exportManifestButton.isEnabled = true
                    val config = report.buildConfig
                    scanSummaryText.text = buildString {
                        append(getString(R.string.scan_complete, report.entryCount))
                        append("\n")
                        append(getString(R.string.scan_gradle_roots, report.gradleRoots.size))
                        append("\n")
                        append(getString(R.string.scan_modules, report.modules.joinToString().ifBlank { "—" }))
                        append("\n")
                        append("Gradle: ${config.gradleVersion ?: "unknown"}")
                        append(" · AGP: ${config.androidGradlePluginVersion ?: "unknown"}")
                        append(" · Kotlin: ${config.kotlinVersion ?: "unknown"}")
                        append("\n")
                        append("SDK: compile ${config.compileSdk ?: "?"}, min ${config.minSdk ?: "?"}, target ${config.targetSdk ?: "?"}")
                        append("\n")
                        append(getString(R.string.scan_manifests, report.manifests.size))
                        append("\n")
                        append(getString(R.string.scan_resource_dirs, report.resourceDirectories.size))
                        append("\n")
                        append(getString(R.string.scan_resource_entries, report.resourceEntries.size))
                        append("\n")
                        append("Resource QA: ${report.resourceQaFindings.size} findings")
                        append(" · errors: ${report.resourceQaFindings.count { it.severity == com.revanss.app.analysis.ResourceQaAnalyzer.Severity.ERROR }}")
                        append(" · warnings: ${report.resourceQaFindings.count { it.severity == com.revanss.app.analysis.ResourceQaAnalyzer.Severity.WARNING }}")
                        append("\n")
                        append("Scan manifest: ${report.scanManifest.resources.size} resources · ${report.scanManifest.sourceStrings.size} source strings")
                        append("\n")
                        val classifications = report.hardcodedStringCandidates.groupingBy { it.classification }.eachCount()
                        append("Hardcoded UI candidates: ${report.hardcodedStringCandidates.size}")
                        append(" · translatable: ${classifications[com.revanss.app.analysis.HardcodedStringScanner.Classification.TRANSLATABLE] ?: 0}")
                        append(" · protected: ${classifications[com.revanss.app.analysis.HardcodedStringScanner.Classification.PROTECTED] ?: 0}")
                        append(" · technical: ${classifications[com.revanss.app.analysis.HardcodedStringScanner.Classification.TECHNICAL] ?: 0}")
                        append(" · duplicate: ${classifications[com.revanss.app.analysis.HardcodedStringScanner.Classification.DUPLICATE] ?: 0}")
                        append(" · uncertain: ${classifications[com.revanss.app.analysis.HardcodedStringScanner.Classification.UNCERTAIN] ?: 0}")
                        append("\n")
                        append(getString(R.string.scan_locales, report.localeQualifiers.joinToString().ifBlank { "—" }))
                        if (report.warnings.isNotEmpty()) {
                            append("\n\n")
                            append(report.warnings.joinToString("\n"))
                        }
                    }
                }.onFailure { error ->
                    latestManifestJson = null
                    exportManifestButton.isEnabled = false
                    scanSummaryText.text = getString(
                        R.string.scan_failed,
                        error.message ?: getString(R.string.unknown_error)
                    )
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        selectedProjectText = findViewById(R.id.selectedProjectText)
        scanSummaryText = findViewById(R.id.scanSummaryText)
        exportManifestButton = findViewById(R.id.exportManifestButton)
        exportManifestButton.setOnClickListener {
            latestManifestJson?.let { snapshot ->
                pendingManifestJson = snapshot
                manifestExporter.launch("revanss-scan-manifest.json")
            }
        }
        findViewById<Button>(R.id.translationMemoryButton).setOnClickListener {
            startActivity(Intent(this, TranslationMemoryActivity::class.java))
        }
        findViewById<Button>(R.id.importProjectButton).setOnClickListener {
            projectPicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
        }
    }

    override fun onDestroy() {
        scanGeneration++
        super.onDestroy()
    }

    private fun persistReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Some document providers do not offer persistable permissions.
        }
    }

    private fun queryDisplayName(uri: Uri): String? = contentResolver.query(
        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        else null
    }
}
