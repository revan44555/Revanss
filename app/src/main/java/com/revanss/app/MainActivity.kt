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
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.ApkArchiveInspector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var selectedApkText: TextView
    private lateinit var apkSummaryText: TextView
    private lateinit var apkProgressBar: ProgressBar
    private lateinit var apkStepsContainer: View
    private lateinit var stepLabels: List<TextView>
    private lateinit var stepIndicators: List<TextView>
    private val stepAnimators = mutableMapOf<Int, ObjectAnimator>()
    private var apkScanJob: Job? = null
    private var apkUiFailed = false
    private var apkUiFinished = false

    @Volatile
    private var scanGeneration = 0

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // A dismissed picker is not a new attempt. Keep the previous result/error visible.
        if (uri == null) return@registerForActivityResult

        apkScanJob?.cancel()
        apkScanJob = null
        val currentGeneration = ++scanGeneration
        resetApkUi()
        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        selectedApkText.text = getString(R.string.apk_selected, name)
        startApkInspection(uri, currentGeneration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        selectedApkText = findViewById(R.id.selectedApkText)
        apkSummaryText = findViewById(R.id.apkSummaryText)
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
        resetApkUi()
    }

    private fun startApkInspection(uri: Uri, currentGeneration: Int) {
        apkUiFailed = false
        apkUiFinished = false
        apkSummaryText.setText(R.string.apk_scan_in_progress)
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        apkProgressBar.visibility = View.VISIBLE
        apkStepsContainer.visibility = View.VISIBLE
        showApkStep(ApkArchiveInspector.InspectionStep.ARCHIVE)

        apkScanJob = lifecycleScope.launch {
            val scanContext = currentCoroutineContext()
            val result = try {
                val report = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        ApkArchiveInspector().inspectWithProgress(
                            input,
                            cancellationCheck = { scanContext.ensureActive() },
                            progressCheck = { step ->
                                if (currentGeneration == scanGeneration) {
                                    runOnUiThread {
                                        if (currentGeneration == scanGeneration &&
                                            !isFinishing && !isDestroyed
                                        ) {
                                            showApkStep(step)
                                        }
                                    }
                                }
                            }
                        )
                    } ?: error("The selected APK could not be opened.")
                }
                Result.success(report)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }

            if (isFinishing || isDestroyed || currentGeneration != scanGeneration) return@launch
            apkScanJob = null
            result.onSuccess { report ->
                if (report.isLikelyApk) {
                    showApkSuccess(report)
                } else {
                    showApkError(getString(R.string.apk_invalid))
                }
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.unknown_error)
                showApkError(message)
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
        completeApkSteps()
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        apkSummaryText.text = buildApkSummary(report)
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

    private fun present(found: Boolean): String =
        getString(if (found) R.string.apk_summary_found else R.string.apk_summary_missing)

    override fun onDestroy() {
        scanGeneration++
        apkScanJob?.cancel()
        apkScanJob = null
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
