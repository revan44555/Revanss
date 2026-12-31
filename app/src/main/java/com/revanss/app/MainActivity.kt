package com.revanss.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.app.AlertDialog
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.revanss.app.analysis.ApkArchiveInspector
import com.revanss.app.analysis.ArscResourceTableInspector
import com.revanss.app.analysis.ProjectMetadataDatabase
import com.revanss.app.analysis.ProjectMetadataRepository
import com.revanss.app.analysis.ResourceQaAnalyzer
import com.revanss.app.analysis.ResourceMergeEngine
import com.revanss.app.analysis.ResourcePatchPlanner
import com.revanss.app.analysis.ScanManifestMapper
import com.revanss.app.analysis.ScanToTranslationMemoryMapper
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import android.widget.Toast

class MainActivity : ComponentActivity() {
    private lateinit var selectedApkText: TextView
    private lateinit var projectNameInput: EditText
    private lateinit var projectMetadataText: TextView
    private var storedSourceLocale: String? = null
    private lateinit var apkSummaryText: TextView
    private lateinit var apkProgressBar: ProgressBar
    private lateinit var apkStepsContainer: View
    private lateinit var stepLabels: List<TextView>
    private lateinit var stepIndicators: List<TextView>
    private val stepAnimators = mutableMapOf<Int, ObjectAnimator>()
    private var apkUiFailed = false
    private var apkUiFinished = false
    private var lastScanReport: ApkArchiveInspector.Report? = null
    private var existingValuesXml: String? = null
    private var confirmedSourceLocale: String? = null
    private lateinit var patchSummaryText: TextView
    private lateinit var qaFindingsText: TextView
    private val pendingExports = ArrayDeque<Pair<String, String>>()

    private val projectMetadataRepository by lazy {
        ProjectMetadataRepository(
            ProjectMetadataDatabase.getInstance(applicationContext).projectMetadataDao()
        )
    }

    private val tmRepository by lazy {
        TranslationMemoryRepository(
            TranslationMemoryDatabase.getInstance(applicationContext).translationMemoryDao()
        )
    }

    private val existingValuesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use(::readBoundedText)
                        ?: error("Could not open the selected values file.")
                }
            }
            result.onSuccess { xml ->
                existingValuesXml = xml
                Toast.makeText(this@MainActivity, getString(R.string.patch_loaded), Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                existingValuesXml = null
                Toast.makeText(this@MainActivity, getString(R.string.patch_load_failed, error.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    private val exportFileLauncher: ActivityResultLauncher<String> = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/xml")
    ) { uri: android.net.Uri? ->
        if (uri == null) {
            pendingExports.clear()
            return@registerForActivityResult
        }
        val (_, content) = pendingExports.firstOrNull() ?: return@registerForActivityResult
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the selected file.")
                }
            }
            result.onSuccess {
                pendingExports.removeFirst()
                if (pendingExports.isNotEmpty()) {
                    exportFileLauncher.launch(pendingExports.first().first)
                } else {
                    patchSummaryText.setText(R.string.patch_exported)
                    Toast.makeText(this@MainActivity, getString(R.string.patch_exported), Toast.LENGTH_LONG).show()
                }
            }.onFailure { error ->
                pendingExports.clear()
                patchSummaryText.text = getString(R.string.patch_export_failed, error.message ?: "")
            }
        }
    }

    private val workManager by lazy { WorkManager.getInstance(applicationContext) }

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // A dismissed picker is not a new attempt. Keep the previous result/error visible.
        if (uri == null) return@registerForActivityResult

        resetApkUi()
        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        selectedApkText.text = getString(R.string.apk_selected, name)
        startApkInspection(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        selectedApkText = findViewById(R.id.selectedApkText)
        apkSummaryText = findViewById(R.id.apkSummaryText)
        patchSummaryText = findViewById(R.id.patchSummaryText)
        qaFindingsText = findViewById(R.id.qaFindingsText)
        projectNameInput = findViewById(R.id.projectNameInput)
        projectMetadataText = findViewById(R.id.projectMetadataText)
        apkProgressBar = findViewById(R.id.apkProgressBar)
        apkStepsContainer = findViewById(R.id.apkStepsContainer)
        stepLabels = listOf(
            findViewById(R.id.apkStepArchiveText),
            findViewById(R.id.apkStepMetadataText),
            findViewById(R.id.apkStepResourcesText),
            findViewById(R.id.apkStepReportText)
        )
        stepIndicators = listOf(
            findViewById(R.id.apkStepArchiveIndicator),
            findViewById(R.id.apkStepMetadataIndicator),
            findViewById(R.id.apkStepResourcesIndicator),
            findViewById(R.id.apkStepReportIndicator)
        )

        findViewById<Button>(R.id.importApkButton).setOnClickListener {
            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
        }
        findViewById<Button>(R.id.translationMemoryButton).setOnClickListener {
            startActivity(Intent(this, TranslationMemoryActivity::class.java))
        }
        findViewById<Button>(R.id.glossaryButton).setOnClickListener {
            startActivity(Intent(this, GlossaryActivity::class.java))
        }
        findViewById<Button>(R.id.providerSettingsButton).setOnClickListener {
            startActivity(Intent(this, ProviderSettingsActivity::class.java))
        }
        findViewById<Button>(R.id.saveProjectButton).setOnClickListener {
            lifecycleScope.launch {
                projectMetadataRepository.saveProjectName(projectNameInput.text.toString())
                Toast.makeText(this@MainActivity, getString(R.string.project_saved), Toast.LENGTH_LONG).show()
                loadProjectMetadata()
            }
        }
        findViewById<Button>(R.id.loadExistingValuesButton).setOnClickListener {
            existingValuesLauncher.launch(arrayOf("application/xml", "text/xml", "application/octet-stream"))
        }
        findViewById<Button>(R.id.preparePatchButton).setOnClickListener {
            prepareTurkishPatch()
        }
        findViewById<Button>(R.id.importScanTmButton).setOnClickListener {
            importScanToTm()
        }
        findViewById<Button>(R.id.exportPatchButton).setOnClickListener {
            if (pendingExports.isNotEmpty()) {
                exportFileLauncher.launch(pendingExports.first().first)
            }
        }
        resetApkUi()
        loadProjectMetadata(restoreConfirmation = true)
        observeApkScan()
    }

    /** Loads local-only project metadata; optionally restores the confirmed source locale. */
    private fun loadProjectMetadata(restoreConfirmation: Boolean = false) {
        lifecycleScope.launch {
            val metadata = projectMetadataRepository.get()
            storedSourceLocale = metadata.sourceLocale.takeIf { metadata.sourceLocaleConfirmed }
            if (restoreConfirmation) {
                confirmedSourceLocale = storedSourceLocale
            }
            if (projectNameInput.text.toString() != metadata.projectName) {
                projectNameInput.setText(metadata.projectName)
            }
            projectMetadataText.text = buildString {
                append(
                    getString(
                        R.string.project_source_locale,
                        storedSourceLocale ?: getString(R.string.project_not_confirmed)
                    )
                )
                if (metadata.lastScanSummary.isNotBlank()) {
                    append('\n')
                    append(getString(R.string.project_last_scan, metadata.lastScanSummary))
                }
            }
        }
    }

    private fun startApkInspection(uri: Uri) {
        apkUiFailed = false
        apkUiFinished = false
        apkSummaryText.setText(R.string.apk_scan_in_progress)
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        apkProgressBar.visibility = View.VISIBLE
        apkStepsContainer.visibility = View.VISIBLE
        showApkStep(ApkArchiveInspector.InspectionStep.ARCHIVE)

        val request = OneTimeWorkRequestBuilder<ApkScanWorker>()
            .setInputData(Data.Builder().putString(ApkScanWorker.KEY_URI, uri.toString()).build())
            .build()
        workManager.enqueueUniqueWork(
            ApkScanWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Observes the unique scan work so progress and results survive recreation. */
    private fun observeApkScan() {
        workManager.getWorkInfosForUniqueWorkLiveData(ApkScanWorker.UNIQUE_WORK_NAME)
            .observe(this) { workInfos ->
                val workInfo = workInfos.firstOrNull { it.state != WorkInfo.State.CANCELLED }
                    ?: workInfos.firstOrNull() ?: return@observe
                when (workInfo.state) {
                    WorkInfo.State.RUNNING -> {
                        val stepName = workInfo.progress.getString(ApkScanWorker.KEY_STEP)
                        val step = stepName?.let {
                            runCatching { ApkArchiveInspector.InspectionStep.valueOf(it) }.getOrNull()
                        }
                        if (step != null) showApkStep(step)
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val report = ApkScanResultHolder.report
                        if (report == null) {
                            showApkError(getString(R.string.unknown_error))
                        } else if (report.isLikelyApk) {
                            showApkSuccess(report)
                        } else {
                            showApkError(getString(R.string.apk_invalid))
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val message = workInfo.outputData.getString(ApkScanWorker.KEY_ERROR)
                            ?.takeIf { it.isNotBlank() } ?: getString(R.string.unknown_error)
                        showApkError(message)
                    }
                    else -> Unit
                }
            }
    }

    private fun showApkStep(step: ApkArchiveInspector.InspectionStep) {
        if (apkUiFailed || apkUiFinished) return
        if (step == ApkArchiveInspector.InspectionStep.COMPLETE) {
            completeApkSteps()
            return
        }
        val activeIndex = when (step) {
            ApkArchiveInspector.InspectionStep.ARCHIVE -> 0
            ApkArchiveInspector.InspectionStep.METADATA -> 1
            ApkArchiveInspector.InspectionStep.RESOURCES -> 2
            ApkArchiveInspector.InspectionStep.COMPLETE -> 3
        }
        cancelStepAnimations()
        stepLabels.forEachIndexed { index, label ->
            val color = when {
                index < activeIndex -> getColor(R.color.revanss_success)
                index == activeIndex -> getColor(R.color.revanss_accent)
                else -> getColor(R.color.revanss_pending)
            }
            label.alpha = 1f
            label.setTextColor(color)
            stepIndicators[index].alpha = 1f
            stepIndicators[index].setTextColor(color)
        }
        val animator = ObjectAnimator.ofFloat(
            stepLabels[activeIndex],
            View.ALPHA,
            0.45f,
            1f
        ).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        stepAnimators[activeIndex] = animator
        animator.start()
    }

    private fun completeApkSteps() {
        apkUiFinished = true
        cancelStepAnimations()
        apkProgressBar.visibility = View.GONE
        stepLabels.forEach { label ->
            label.alpha = 1f
            label.setTextColor(getColor(R.color.revanss_success))
        }
        stepIndicators.forEach { indicator ->
            indicator.alpha = 1f
            indicator.setTextColor(getColor(R.color.revanss_success))
        }
    }

    private fun showApkSuccess(report: ApkArchiveInspector.Report) {
        if (apkUiFailed) return
        lastScanReport = report
        findViewById<Button>(R.id.preparePatchButton).isEnabled = true
        findViewById<Button>(R.id.importScanTmButton).isEnabled = true
        findViewById<Button>(R.id.exportPatchButton).isEnabled = false
        pendingExports.clear()
        runQaFindings(report)
        completeApkSteps()
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        apkSummaryText.text = buildApkSummary(report)
        lifecycleScope.launch {
            projectMetadataRepository.recordScanSummary(selectedApkText.text.toString())
            loadProjectMetadata()
        }
    }

    private fun showApkError(message: String) {
        apkUiFailed = true
        apkUiFinished = true
        cancelStepAnimations()
        apkProgressBar.visibility = View.GONE
        apkStepsContainer.visibility = View.VISIBLE
        stepLabels.forEach { label ->
            label.alpha = 1f
            label.setTextColor(getColor(R.color.revanss_error))
        }
        stepIndicators.forEach { indicator ->
            indicator.alpha = 1f
            indicator.setTextColor(getColor(R.color.revanss_error))
        }
        apkSummaryText.text = getString(R.string.apk_scan_failed, message)
        apkSummaryText.setTextColor(getColor(R.color.revanss_error))
    }

    private fun resetApkUi() {
        apkUiFailed = false
        apkUiFinished = false
        lastScanReport = null
        confirmedSourceLocale = null
        pendingExports.clear()
        qaFindingsText.setText(R.string.qa_findings_wait)
        findViewById<Button>(R.id.preparePatchButton).isEnabled = false
        findViewById<Button>(R.id.importScanTmButton).isEnabled = false
        findViewById<Button>(R.id.exportPatchButton).isEnabled = false
        patchSummaryText.setText(R.string.patch_no_scan)
        cancelStepAnimations()
        apkProgressBar.visibility = View.GONE
        apkStepsContainer.visibility = View.GONE
        selectedApkText.setText(R.string.no_apk_selected)
        apkSummaryText.setText(R.string.apk_ready)
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        val pendingColor = getColor(R.color.revanss_pending)
        stepLabels.forEach { label ->
            label.alpha = 1f
            label.setTextColor(pendingColor)
        }
        stepIndicators.forEach { indicator ->
            indicator.alpha = 1f
            indicator.setTextColor(pendingColor)
        }
    }

    private fun cancelStepAnimations() {
        stepAnimators.values.forEach { it.cancel() }
        stepAnimators.clear()
    }

    private fun buildApkSummary(report: ApkArchiveInspector.Report): String = buildString {
        append(getString(
            R.string.apk_scan_summary,
            report.entryCount,
            report.totalUncompressedBytes / (1024 * 1024),
            report.dexFiles.size,
            report.nativeAbis.size,
            report.assetFiles.size
        ))
        append("\n")
        append(getString(R.string.apk_summary_hash, report.sha256))
        append("\n")
        append(getString(
            R.string.apk_summary_components,
            present(report.hasManifest),
            present(report.hasResourceTable),
            present(report.hasClassesDex)
        ))
        report.resourceTableReport?.let { table ->
            append("\n")
            append(getString(
                R.string.apk_summary_resource_entries,
                table.resourceCount,
                table.stringValueCount,
                table.complexEntryCount
            ))
        }
        report.manifestMetadata?.let { metadata ->
            append("\n\n")
            append(getString(
                R.string.apk_summary_package,
                metadata.packageName ?: getString(R.string.apk_summary_unknown)
            ))
            append("\n")
            append(getString(
                R.string.apk_summary_version,
                metadata.versionName ?: metadata.versionCode?.toString() ?: getString(R.string.apk_summary_unknown)
            ))
            append("\n")
            append(getString(R.string.apk_summary_sdk, metadata.minSdk ?: "?", metadata.targetSdk ?: "?"))
            append("\n")
            append(getString(
                R.string.apk_summary_label,
                metadata.applicationLabel ?: getString(R.string.apk_summary_not_declared)
            ))
            if (metadata.permissions.isNotEmpty()) {
                append("\n")
                append(getString(R.string.apk_summary_permissions, metadata.permissions.joinToString()))
            }
        }
        if (report.warnings.isNotEmpty()) {
            append("\n\n")
            append(report.warnings.joinToString("\n"))
        }
    }

    /** Runs the deterministic resource QA pass over the inspected APK and lists findings. */
    private fun runQaFindings(report: ApkArchiveInspector.Report) {
        val tableReport = report.resourceTableReport ?: run {
            qaFindingsText.setText(R.string.patch_no_resources)
            return
        }
        lifecycleScope.launch {
            try {
                val manifest = withContext(Dispatchers.Default) {
                    ScanManifestMapper.fromArscAndDex(tableReport, report.dexStringReports)
                }
                val findings = withContext(Dispatchers.Default) {
                    ResourceQaAnalyzer().analyze(manifest.resources)
                }
                if (findings.isEmpty()) {
                    qaFindingsText.setText(R.string.qa_findings_clear)
                } else {
                    val shown = findings.take(8)
                    qaFindingsText.text = buildString {
                        append(getString(R.string.qa_findings_summary, findings.size, shown.size))
                        shown.forEach { finding ->
                            append("\n• ")
                            append(finding.severity)
                            append(" ")
                            append(finding.code)
                            append(": ")
                            append(finding.message)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                qaFindingsText.text = error.message ?: getString(R.string.unknown_error)
            }
        }
    }

    private fun prepareTurkishPatch() {
        val report = lastScanReport ?: run {
            patchSummaryText.setText(R.string.patch_no_scan)
            return
        }
        val tableReport = report.resourceTableReport
        if (tableReport == null) {
            patchSummaryText.setText(R.string.patch_no_resources)
            return
        }
        val locale = confirmedSourceLocale
        if (locale == null) {
            promptSourceLocale(report)
        } else {
            startPatchPreparation(report, locale)
        }
    }

    /** Original-locale metadata is only recorded after explicit user confirmation. */
    private fun importScanToTm() {
        val report = lastScanReport ?: return
        val tableReport = report.resourceTableReport ?: return
        val sourceLocale = confirmedSourceLocale ?: "en"
        if (sourceLocale.equals("tr", ignoreCase = true)) {
            Toast.makeText(this, getString(R.string.patch_no_translations), Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            try {
                val manifest = withContext(Dispatchers.Default) {
                    ScanManifestMapper.fromArscAndDex(tableReport, report.dexStringReports, sourceLocale)
                }
                val mapped = withContext(Dispatchers.Default) {
                    ScanToTranslationMemoryMapper.map(manifest, sourceLocale, "tr")
                }
                val inserted = withContext(Dispatchers.IO) { tmRepository.addAllIfAbsent(mapped.segments) }
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.patch_scan_imported, inserted.inserted, inserted.skipped),
                    Toast.LENGTH_LONG
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, error.message ?: getString(R.string.unknown_error), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun promptSourceLocale(report: ApkArchiveInspector.Report) {
        val input = EditText(this).apply {
            hint = getString(R.string.patch_source_locale_hint)
            setText(storedSourceLocale ?: "en")
            inputType = android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.patch_source_locale_title)
            .setMessage(R.string.patch_source_locale_message)
            .setView(input)
            .setPositiveButton(R.string.patch_confirm) { _, _ ->
                val locale = input.text.toString().trim()
                if (locale.isEmpty()) {
                    patchSummaryText.setText(R.string.patch_locale_required)
                    return@setPositiveButton
                }
                confirmedSourceLocale = locale
                lifecycleScope.launch {
                    projectMetadataRepository.confirmSourceLocale(locale)
                    loadProjectMetadata()
                }
                startPatchPreparation(report, locale)
            }
            .setNegativeButton(R.string.patch_cancel) { _, _ ->
                patchSummaryText.setText(R.string.patch_locale_required)
            }
            .show()
    }

    private fun startPatchPreparation(report: ApkArchiveInspector.Report, sourceLocale: String) {
        val tableReport = report.resourceTableReport ?: return
        lifecycleScope.launch {
            try {
                val manifest = withContext(Dispatchers.Default) {
                    ScanManifestMapper.fromArscAndDex(tableReport, report.dexStringReports, sourceLocale)
                }
                val segments = withContext(Dispatchers.IO) { tmRepository.listApprovedForTarget("tr") }
                val (plan, merge) = withContext(Dispatchers.Default) {
                    val plan = ResourcePatchPlanner().plan(manifest, segments, "tr")
                    val merge = if (plan.canDeliver) {
                        ResourceMergeEngine().merge(existingValuesXml, plan)
                    } else {
                        null
                    }
                    plan to merge
                }
                if (plan.canDeliver && merge != null) {
                    pendingExports.clear()
                    pendingExports.addLast("revanss-values-tr.xml" to merge.mergedXml)
                    pendingExports.addLast("locale_config.xml" to plan.localeConfigXml)
                    pendingExports.addLast("revanss-patch-metadata.json" to patchMetadataJson(plan, merge, sourceLocale))
                    merge.backupXml?.let { pendingExports.addLast("revanss-values-tr-backup.xml" to it) }
                    findViewById<Button>(R.id.exportPatchButton).isEnabled = true
                    patchSummaryText.text = getString(
                        R.string.patch_ready,
                        plan.readyEntries.size,
                        merge.added.size,
                        merge.updated.size
                    )
                } else {
                    findViewById<Button>(R.id.exportPatchButton).isEnabled = false
                    pendingExports.clear()
                    patchSummaryText.text = if (plan.findings.isEmpty()) {
                        getString(R.string.patch_no_translations)
                    } else {
                        plan.findings.joinToString("\n") { "${it.severity}: ${it.message}" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                findViewById<Button>(R.id.exportPatchButton).isEnabled = false
                pendingExports.clear()
                patchSummaryText.text = error.message ?: getString(R.string.unknown_error)
            }
        }
    }

    private fun patchMetadataJson(
        plan: ResourcePatchPlanner.PatchPlan,
        merge: ResourceMergeEngine.MergeResult,
        sourceLocale: String
    ): String = buildString {
        append("{\"sourceLocale\":\"")
        append(sourceLocale.replace("\\", "\\\\").replace("\"", "\\\""))
        append("\",\"targetLocale\":\"").append(plan.targetLocale)
        append("\",\"readyCount\":").append(plan.readyEntries.size)
        append(",\"addedCount\":").append(merge.added.size)
        append(",\"updatedCount\":").append(merge.updated.size)
        append("}")
    }

    private fun readBoundedText(input: InputStream): String {
        val builder = StringBuilder()
        val buffer = CharArray(8192)
        var total = 0
        val reader = input.reader(Charsets.UTF_8)
        while (true) {
            val read = reader.read(buffer)
            if (read < 0) break
            total += read
            require(total <= 10 * 1024 * 1024) { "Values file exceeds the 10 MiB limit." }
            builder.append(buffer, 0, read)
        }
        return builder.toString()
    }

    private fun present(found: Boolean): String =
        getString(if (found) R.string.apk_summary_found else R.string.apk_summary_missing)

    override fun onDestroy() {
        // The scan work is owned by WorkManager and intentionally survives
        // Activity destruction so it can resume when the screen returns.
        cancelStepAnimations()
        super.onDestroy()
    }

    private fun persistReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
    }

    private fun queryDisplayName(uri: Uri): String? = contentResolver.query(
        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        else null
    }
}
