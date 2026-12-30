package com.revanss.app

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.ApkArchiveInspector
import com.revanss.app.analysis.ProjectZipInspector
import com.revanss.app.analysis.ScanToTranslationMemoryMapper
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var selectedProjectText: TextView
    private lateinit var scanSummaryText: TextView
    private lateinit var exportManifestButton: Button
    private lateinit var scanToMemoryButton: Button
    private var latestScanReport: ProjectZipInspector.Report? = null
    private var latestManifestJson: String? = null
    private var pendingManifestJson: String? = null
    private var scanGeneration = 0
    private var scanJob: Job? = null
    private var apkScanJob: Job? = null
    private var translationPreviewJob: Job? = null
    private var translationPreviewDialog: AlertDialog? = null

    private val manifestExporter = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingManifestJson
        pendingManifestJson = null
        if (uri != null && json != null) {
            lifecycleScope.launch {
                val result = try {
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(json)
                        } ?: error("The selected destination could not be opened.")
                    }
                    Result.success(Unit)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }

                if (isFinishing || isDestroyed) return@launch
                result.onSuccess {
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
    }



    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        apkScanJob?.cancel()
        apkScanJob = null
        scanJob?.cancel()
        scanJob = null
        translationPreviewJob?.cancel()
        translationPreviewJob = null
        translationPreviewDialog?.dismiss()
        translationPreviewDialog = null
        val currentGeneration = ++scanGeneration
        latestManifestJson = null
        latestScanReport = null
        exportManifestButton.isEnabled = false
        scanToMemoryButton.isEnabled = false
        if (uri == null) {
            selectedProjectText.text = getString(R.string.no_project_selected)
            scanSummaryText.text = ""
            return@registerForActivityResult
        }

        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        selectedProjectText.text = getString(R.string.apk_selected, name)
        scanSummaryText.text = getString(R.string.apk_scan_in_progress)

        apkScanJob = lifecycleScope.launch {
            val scanContext = currentCoroutineContext()
            val result = try {
                val report = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        ApkArchiveInspector().inspect(input) {
                            scanContext.ensureActive()
                        }
                    } ?: error("The selected APK could not be opened.")
                }
                Result.success(report)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }

            if (isFinishing || isDestroyed || currentGeneration != scanGeneration) return@launch
            result.onSuccess { report ->
                scanSummaryText.text = buildString {
                    append(getString(
                        R.string.apk_scan_summary,
                        report.entryCount,
                        report.totalUncompressedBytes / (1024 * 1024),
                        report.dexFiles.size,
                        report.nativeAbis.size,
                        report.assetFiles.size
                    ))
                    append("\nSHA-256: ")
                    append(report.sha256)
                    append("\nManifest: ")
                    append(if (report.hasManifest) "found" else "missing")
                    append(" · resources.arsc: ")
                    append(if (report.hasResourceTable) "found" else "missing")
                    append(" · classes.dex: ")
                    append(if (report.hasClassesDex) "found" else "missing")
                    report.resourceTableReport?.let { table ->
                        append("\nResource entries: ")
                        append(table.resourceCount)
                        append(" · string values: ")
                        append(table.stringValueCount)
                        append(" · complex entries: ")
                        append(table.complexEntryCount)
                    }
                    report.manifestMetadata?.let { metadata ->
                        append("\n\nPackage: ")
                        append(metadata.packageName ?: "unknown")
                        append("\nVersion: ")
                        append(metadata.versionName ?: metadata.versionCode?.toString() ?: "unknown")
                        append("\nSDK: min ")
                        append(metadata.minSdk ?: "?")
                        append(", target ")
                        append(metadata.targetSdk ?: "?")
                        append("\nLabel: ")
                        append(metadata.applicationLabel ?: "not declared")
                        if (metadata.permissions.isNotEmpty()) {
                            append("\nPermissions: ")
                            append(metadata.permissions.joinToString())
                        }
                    }
                    if (report.warnings.isNotEmpty()) {
                        append("\n\n")
                        append(report.warnings.joinToString("\n"))
                    }
                }
            }.onFailure { error ->
                scanSummaryText.text = getString(
                    R.string.apk_scan_failed,
                    error.message ?: getString(R.string.unknown_error)
                )
            }
        }
    }

    private val projectPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        scanJob?.cancel()
        scanJob = null
        apkScanJob?.cancel()
        apkScanJob = null
        translationPreviewJob?.cancel()
        translationPreviewJob = null
        translationPreviewDialog?.dismiss()
        translationPreviewDialog = null
        val currentGeneration = ++scanGeneration
        if (uri == null) {
            latestManifestJson = null
            latestScanReport = null
            exportManifestButton.isEnabled = false
            scanToMemoryButton.isEnabled = false
            selectedProjectText.text = getString(R.string.no_project_selected)
            scanSummaryText.text = ""
            return@registerForActivityResult
        }

        latestManifestJson = null
        latestScanReport = null
        exportManifestButton.isEnabled = false
        scanToMemoryButton.isEnabled = false
        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        selectedProjectText.text = getString(R.string.project_selected, name)
        scanSummaryText.text = getString(R.string.scan_in_progress)

        scanJob = lifecycleScope.launch {
            val result = try {
                val scanContext = currentCoroutineContext()
                val report = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        ProjectZipInspector().inspect(input) {
                            scanContext.ensureActive()
                        }
                    } ?: error("The selected document could not be opened.")
                }
                val manifestJson = withContext(Dispatchers.Default) {
                    scanContext.ensureActive()
                    report.scanManifest.toJson()
                }
                Result.success(report to manifestJson)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }

            if (isFinishing || isDestroyed || currentGeneration != scanGeneration) return@launch
            result.onSuccess { (report, manifestJson) ->
                latestScanReport = report
                latestManifestJson = manifestJson
                exportManifestButton.isEnabled = true
                scanToMemoryButton.isEnabled = true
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
                latestScanReport = null
                exportManifestButton.isEnabled = false
                scanToMemoryButton.isEnabled = false
                scanSummaryText.text = getString(
                    R.string.scan_failed,
                    error.message ?: getString(R.string.unknown_error)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        selectedProjectText = findViewById(R.id.selectedProjectText)
        scanSummaryText = findViewById(R.id.scanSummaryText)
        exportManifestButton = findViewById(R.id.exportManifestButton)
        scanToMemoryButton = findViewById(R.id.scanToMemoryButton)
        scanToMemoryButton.setOnClickListener { promptScanToMemoryImport() }
        exportManifestButton.setOnClickListener {
            latestManifestJson?.let { snapshot ->
                pendingManifestJson = snapshot
                manifestExporter.launch("revanss-scan-manifest.json")
            }
        }
        findViewById<Button>(R.id.translationMemoryButton).setOnClickListener {
            startActivity(Intent(this, TranslationMemoryActivity::class.java))
        }
        findViewById<Button>(R.id.importApkButton).setOnClickListener {
            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
        }
        findViewById<Button>(R.id.importProjectButton).setOnClickListener {
            projectPicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
        }
    }


    private fun promptScanToMemoryImport() {
        val report = latestScanReport ?: return
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 12, 48, 0) }
        val sourceInput = EditText(this).apply {
            hint = getString(R.string.tm_source_locale); setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT; setText(report.localeQualifiers.firstOrNull() ?: "en")
        }
        val targetInput = EditText(this).apply {
            hint = getString(R.string.tm_target_locale); setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT; setText("tr")
        }
        container.addView(sourceInput); container.addView(targetInput)
        AlertDialog.Builder(this).setTitle(R.string.scan_to_tm_title).setMessage(R.string.scan_to_tm_description)
            .setView(container).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.scan_to_tm_preview) { _, _ ->
                val sourceTag = sourceInput.text.toString()
                val targetTag = targetInput.text.toString()
                val previewGeneration = scanGeneration
                translationPreviewJob?.cancel()
                translationPreviewJob = lifecycleScope.launch {
                    val mappingResult = try {
                        Result.success(withContext(Dispatchers.Default) {
                            ScanToTranslationMemoryMapper.map(report.scanManifest, sourceTag, targetTag)
                        })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Result.failure(error)
                    }

                    if (isFinishing || isDestroyed ||
                        previewGeneration != scanGeneration || latestScanReport !== report
                    ) return@launch
                    mappingResult.onSuccess { mapped ->
                        if (mapped.segments.isEmpty()) {
                            Toast.makeText(this@MainActivity, R.string.scan_to_tm_empty, Toast.LENGTH_LONG).show()
                        } else {
                            translationPreviewDialog = AlertDialog.Builder(this@MainActivity)
                                .setTitle(R.string.scan_to_tm_confirm_title)
                                .setMessage(getString(
                                    R.string.scan_to_tm_confirm_message,
                                    mapped.resourceSegments,
                                    mapped.hardcodedSegments,
                                    mapped.segments.size
                                ))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(R.string.scan_to_tm_import) { _, _ ->
                                    if (previewGeneration != scanGeneration || latestScanReport !== report) {
                                        return@setPositiveButton
                                    }
                                    lifecycleScope.launch {
                                        if (previewGeneration != scanGeneration || latestScanReport !== report) {
                                            return@launch
                                        }
                                        val insertResult = try {
                                            Result.success(withContext(Dispatchers.IO) {
                                                val repository = TranslationMemoryRepository(
                                                    TranslationMemoryDatabase.getInstance(applicationContext)
                                                        .translationMemoryDao()
                                                )
                                                repository.addAllIfAbsent(mapped.segments)
                                            })
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            Result.failure(error)
                                        }

                                        if (isFinishing || isDestroyed) return@launch
                                        insertResult.onSuccess { inserted ->
                                            Toast.makeText(
                                                this@MainActivity,
                                                getString(R.string.scan_to_tm_imported, inserted.inserted, inserted.skipped),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure { error ->
                                            Toast.makeText(
                                                this@MainActivity,
                                                getString(R.string.scan_to_tm_failed, error.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }.create().also { dialog ->
                                    dialog.setOnDismissListener {
                                        if (translationPreviewDialog === dialog) translationPreviewDialog = null
                                    }
                                    dialog.show()
                                }
                        }
                    }.onFailure { error ->
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.scan_to_tm_failed, error.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }.show()
    }


    override fun onDestroy() {
        scanGeneration++
        scanJob?.cancel()
        scanJob = null
        apkScanJob?.cancel()
        apkScanJob = null
        translationPreviewJob?.cancel()
        translationPreviewJob = null
        translationPreviewDialog?.dismiss()
        translationPreviewDialog = null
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
