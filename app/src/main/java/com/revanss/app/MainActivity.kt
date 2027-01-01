package com.revanss.app

import com.revanss.app.analysis.Diagnostics
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.graphics.Typeface
import android.provider.DocumentsContract
import java.util.UUID
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.activity.viewModels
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
import com.revanss.app.analysis.AutoTranslation
import com.revanss.app.analysis.AIProviderPreset
import com.revanss.app.analysis.OpenRouterTranslationProvider
import com.revanss.app.analysis.ProviderConfig
import com.revanss.app.analysis.SecureKeyStore
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryRepository
import com.revanss.app.analysis.WorkflowStep
import com.revanss.app.analysis.WorkflowSteps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import android.widget.Toast
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.PropertyValuesHolder
import android.view.animation.OvershootInterpolator

class MainActivity : FragmentActivity() {
    private lateinit var selectedApkText: TextView
    private var storedSourceLocale: String? = null
    private lateinit var apkSummaryText: TextView
    private lateinit var apkProgressBar: ProgressBar
    private lateinit var apkStepsContainer: View
    private lateinit var stepLabels: List<TextView>
    private lateinit var stepIndicators: List<TextView>
    private val stepAnimators = mutableMapOf<Int, Animator>()
    private lateinit var folderStatusText: TextView
    private lateinit var folderPickButton: Button
    private lateinit var resultTilesContainer: View
    private lateinit var resultDetailsText: TextView
    private lateinit var statEntriesValue: TextView
    private lateinit var statSizeValue: TextView
    private lateinit var statDexValue: TextView
    private lateinit var statAssetsValue: TextView
    private var apkUiFailed = false
    private var apkUiFinished = false
    private val mainViewModel: MainViewModel by viewModels()
    private var lastScanReport: ApkArchiveInspector.Report?
        get() = mainViewModel.lastScanReport
        set(value) { mainViewModel.lastScanReport = value }
    private var existingValuesXml: String?
        get() = mainViewModel.existingValuesXml
        set(value) { mainViewModel.existingValuesXml = value }
    private var confirmedSourceLocale: String?
        get() = mainViewModel.confirmedSourceLocale
        set(value) { mainViewModel.confirmedSourceLocale = value }
    private lateinit var patchSummaryText: TextView
    private lateinit var qaFindingsText: TextView
    private lateinit var nextStepText: TextView
    private var patchExported: Boolean
        get() = mainViewModel.patchExported
        set(value) { mainViewModel.patchExported = value }
    private var scanLogContent = ""
    private val pendingExports: ArrayDeque<Pair<String, String>>
        get() = mainViewModel.pendingExports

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

    private val chooseFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folderUri: Uri? ->
        if (folderUri == null) return@registerForActivityResult
        saveWorkFolder(folderUri)
    }

    private val exportFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folderUri: Uri? ->
        if (folderUri == null) return@registerForActivityResult
        saveWorkFolder(folderUri)
        exportPatchToFolder(folderUri)
    }

    /** Remembers the chosen folder, keeps write access across restarts, and uses its name as the project name. */
    private fun saveWorkFolder(folderUri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                folderUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Provider did not grant a persistable permission; the folder still works for this session.
        }
        val name = folderDisplayName(folderUri)
        uiPreferences.edit()
            .putString(KEY_FOLDER_URI, folderUri.toString())
            .putString(KEY_FOLDER_NAME, name)
            .apply()
        Diagnostics.info("folder", "Çalışma klasörü seçildi: $name")
        refreshNextStep()
        lifecycleScope.launch {
            runCatching { projectMetadataRepository.saveProjectName(name) }
        }
        updateFolderUi()
    }

    /** The saved folder, if it is still readable and writable; otherwise null. */
    private fun usableWorkFolder(): Uri? {
        val saved = uiPreferences.getString(KEY_FOLDER_URI, null)?.let(Uri::parse) ?: return null
        // Listing the folder needs read access as well as write access.
        val granted = contentResolver.persistedUriPermissions.any {
            it.uri == saved && it.isReadPermission && it.isWritePermission
        }
        return saved.takeIf { granted }
    }

    private fun folderDisplayName(folderUri: Uri): String = runCatching {
        DocumentsContract.getTreeDocumentId(folderUri)
            .substringAfter(':')
            .trimEnd('/')
            .substringAfterLast('/')
    }.getOrNull()?.ifBlank { null } ?: getString(R.string.folder_empty_name)

    /** Shows the one action the user should take next, derived from the current state. */
    private fun refreshNextStep() {
        if (!::nextStepText.isInitialized) return
        val hasFolder = uiPreferences.getString(KEY_FOLDER_URI, null) != null
        val hasReport = lastScanReport != null
        val prepared = hasReport && (pendingExports.isNotEmpty() || patchExported)
        val exported = prepared && patchExported && pendingExports.isEmpty()
        val label = when (WorkflowSteps.next(hasReport, prepared, hasFolder, exported)) {
            WorkflowStep.PICK_APK -> R.string.next_step_pick_apk
            WorkflowStep.PREPARE_PATCH -> R.string.next_step_prepare
            WorkflowStep.PICK_FOLDER -> R.string.next_step_pick_folder
            WorkflowStep.EXPORT -> R.string.next_step_export
            WorkflowStep.DONE -> R.string.next_step_done
        }
        nextStepText.setText(label)
    }

    private fun updateFolderUi() {
        val name = uiPreferences.getString(KEY_FOLDER_NAME, null)
        if (name.isNullOrBlank() || usableWorkFolder() == null) {
            folderStatusText.text = getString(R.string.folder_empty)
            folderStatusText.setTextColor(getColor(R.color.revanss_text_secondary))
            folderPickButton.setText(R.string.folder_pick)
        } else {
            folderStatusText.text = getString(R.string.folder_selected, name)
            folderStatusText.setTextColor(getColor(R.color.revanss_success))
            folderPickButton.setText(R.string.folder_change)
        }
    }

    private val uiPreferences by lazy { getSharedPreferences(UI_PREFS, MODE_PRIVATE) }

    /** Writes every pending patch file into the selected folder in one go. */
    private fun exportPatchToFolder(folderUri: Uri) {
        val files = pendingExports.toList()
        if (files.isEmpty()) return
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    files.forEach { (name, content) -> writeToFolder(folderUri, name, content) }
                }
            }
            result.onSuccess {
                Diagnostics.info("export", "Türkçe çıktı klasöre yazıldı", files.joinToString { it.first })
                pendingExports.clear()
                mainViewModel.patchReportSha = null
                patchSummaryText.setText(R.string.patch_exported)
                Toast.makeText(this@MainActivity, getString(R.string.patch_exported), Toast.LENGTH_LONG).show()
                patchExported = true
                refreshNextStep()
            }.onFailure { error ->
                if (error is SecurityException) {
                    // The saved folder grant is no longer usable; ask for the folder again next time.
                    uiPreferences.edit().remove(KEY_FOLDER_URI).apply()
                    updateFolderUi()
                    refreshNextStep()
                    Diagnostics.warn("export", "Klasör izni yok; klasörü yeniden seçin", error.message)
                } else {
                    Diagnostics.error("export", "Dışa aktarma başarısız", error.message)
                }
                patchSummaryText.text = getString(R.string.patch_export_failed, error.message ?: "")
            }
        }
    }

    /** Writes one export file into the folder, overwriting an existing file of the same name. */
    private fun writeToFolder(folderUri: Uri, name: String, content: String) {
        // The folder came from OPEN_DOCUMENT_TREE, so every URI below must be built from the tree.
        val folderDocumentUri = DocumentsContract.buildDocumentUriUsingTree(
            folderUri, DocumentsContract.getTreeDocumentId(folderUri)
        )
        val fileUri = findExistingFile(folderUri, name) ?: DocumentsContract.createDocument(
            contentResolver, folderDocumentUri, mimeTypeFor(name), name
        ) ?: error("Could not create $name in the selected folder.")
        contentResolver.openOutputStream(fileUri, "wt")?.use {
            it.write(content.toByteArray(Charsets.UTF_8))
        } ?: error("Could not write $name.")
    }

    private fun findExistingFile(folderUri: Uri, name: String): Uri? {
        val folderId = DocumentsContract.getTreeDocumentId(folderUri)
        // A tree grant only authorises tree-based URIs; the non-tree children URI fails with SecurityException.
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, folderId)
        contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_DOCUMENT_ID
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(0) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(folderUri, cursor.getString(1))
                }
            }
        }
        return null
    }

    private fun mimeTypeFor(name: String): String = when {
        name.endsWith(".json") -> "application/json"
        else -> "text/xml"
    }

    private val workManager by lazy { WorkManager.getInstance(applicationContext) }
    private val scanStatePreferences by lazy { getSharedPreferences(SCAN_STATE_PREFS, MODE_PRIVATE) }
    private var currentScanWorkId: UUID? = null
    private var scanRestoredFromState = false
    private var currentStepIndex = 0
    /** elapsedRealtime when each step first became active; -1 when the step was never observed. */
    private val stepStartedAt = LongArray(4) { -1L }
    private var stepFinishedAt = -1L
    private var scanStartedWallMillis = 0L

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // A dismissed picker is not a new attempt. Keep the previous result/error visible.
        if (uri == null) return@registerForActivityResult

        resetApkUi()
        persistReadPermission(uri)
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        Diagnostics.info("apk", "APK seçildi: $name")
        selectedApkText.text = getString(R.string.apk_selected, name)
        startApkInspection(uri)
    }

    override fun onResume() {
        super.onResume()
        refreshNextStep()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanRestoredFromState = savedInstanceState?.getString("scan_work_id") != null
        currentScanWorkId = savedInstanceState?.getString("scan_work_id")?.let {
            runCatching { UUID.fromString(it) }.getOrNull()
        }
        val restoredScanLogContent = savedInstanceState?.getString("scan_log_content")
        val restoredSelectedApkText = savedInstanceState?.getString("selected_apk_text")
        setContentView(R.layout.activity_main)
        Diagnostics.info("ui", "Ana ekran açıldı")
        selectedApkText = findViewById(R.id.selectedApkText)
        apkSummaryText = findViewById(R.id.apkSummaryText)
        nextStepText = findViewById(R.id.nextStepText)
        patchSummaryText = findViewById(R.id.patchSummaryText)
        qaFindingsText = findViewById(R.id.qaFindingsText)
        findViewById<Button>(R.id.apkLogButton).setOnClickListener {
            Diagnostics.info("ui", "Tarama günlüğü açıldı")
            showScanLogDialog()
        }
        apkProgressBar = findViewById(R.id.apkProgressBar)
        apkStepsContainer = findViewById(R.id.apkStepsContainer)
        stepLabels = listOf(
            findViewById(R.id.apkStepArchiveText),
            findViewById(R.id.apkStepMetadataText),
            findViewById(R.id.apkStepResourcesText),
            findViewById(R.id.apkStepReportText)
        )
        folderStatusText = findViewById(R.id.folderStatusText)
        folderPickButton = findViewById(R.id.folderPickButton)
        resultTilesContainer = findViewById(R.id.resultTilesContainer)
        resultDetailsText = findViewById(R.id.resultDetailsText)
        statEntriesValue = findViewById(R.id.statEntriesValue)
        statSizeValue = findViewById(R.id.statSizeValue)
        statDexValue = findViewById(R.id.statDexValue)
        statAssetsValue = findViewById(R.id.statAssetsValue)
        stepIndicators = listOf(
            findViewById(R.id.apkStepArchiveIndicator),
            findViewById(R.id.apkStepMetadataIndicator),
            findViewById(R.id.apkStepResourcesIndicator),
            findViewById(R.id.apkStepReportIndicator)
        )
        supportFragmentManager.setFragmentResultListener(
            SourceLocaleDialogFragment.REQUEST_KEY,
            this
        ) { _, bundle ->
            if (!bundle.getBoolean(SourceLocaleDialogFragment.RESULT_CONFIRMED)) {
                patchSummaryText.setText(R.string.patch_locale_required)
                return@setFragmentResultListener
            }
            val rawLocale = bundle.getString(SourceLocaleDialogFragment.RESULT_LOCALE).orEmpty().trim()
            val locale = try {
                ProjectMetadataRepository.canonicalSourceLocale(rawLocale)
            } catch (error: Exception) {
                patchSummaryText.text = error.message ?: getString(R.string.patch_locale_required)
                return@setFragmentResultListener
            }
            val report = lastScanReport
                ?: currentScanWorkId?.let { ApkScanResultHolder.reportFor(it) }
            if (report == null) {
                patchSummaryText.setText(R.string.apk_scan_result_lost)
                return@setFragmentResultListener
            }
            val action = bundle.getString(SourceLocaleDialogFragment.RESULT_ACTION)?.let { value ->
                runCatching { SourceLocaleAction.valueOf(value) }.getOrNull()
            } ?: SourceLocaleAction.PREPARE_PATCH
            lifecycleScope.launch {
                try {
                    projectMetadataRepository.confirmSourceLocale(locale)
                    confirmedSourceLocale = locale
                    loadProjectMetadata()
                    when (action) {
                        SourceLocaleAction.PREPARE_PATCH -> startPatchPreparation(report, locale)
                        SourceLocaleAction.IMPORT_TM -> importScanToTm()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    patchSummaryText.text = error.message ?: getString(R.string.unknown_error)
                }
            }
        }

        findViewById<Button>(R.id.importApkButton).setOnClickListener {
            Diagnostics.info("ui", "APK seç düğmesi")
            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
        }
        findViewById<Button>(R.id.translationMemoryButton).setOnClickListener {
            Diagnostics.info("ui", "Çeviri Hafızası açıldı")
            startActivity(Intent(this, TranslationMemoryActivity::class.java))
        }
        findViewById<Button>(R.id.glossaryButton).setOnClickListener {
            Diagnostics.info("ui", "Sözlük açıldı")
            startActivity(Intent(this, GlossaryActivity::class.java))
        }
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener {
            Diagnostics.info("ui", "Ayarlar açıldı")
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.loadExistingValuesButton).setOnClickListener {
            Diagnostics.info("ui", "Mevcut değerleri yükle düğmesi")
            existingValuesLauncher.launch(arrayOf("application/xml", "text/xml", "application/octet-stream"))
        }
        findViewById<Button>(R.id.preparePatchButton).setOnClickListener {
            Diagnostics.info("ui", "Çeviri yaması hazırla düğmesi")
            prepareTurkishPatch()
        }
        findViewById<Button>(R.id.importScanTmButton).setOnClickListener {
            Diagnostics.info("ui", "Taramadan TM içe aktar düğmesi")
            importScanToTm()
        }
        folderPickButton.setOnClickListener {
            Diagnostics.info("ui", "Klasör seç düğmesi")
            chooseFolderLauncher.launch(null)
        }
        findViewById<Button>(R.id.exportPatchButton).setOnClickListener {
            Diagnostics.info("ui", "Türkçe çıktıyı dışa aktar düğmesi")
            if (pendingExports.isEmpty()) return@setOnClickListener
            val folder = usableWorkFolder()
            if (folder != null) {
                exportPatchToFolder(folder)
            } else {
                exportFolderLauncher.launch(null)
            }
        }
        updateFolderUi()
        resetApkUi(clearScanLog = false, clearScanState = false)
        if (restoredSelectedApkText != null) {
            selectedApkText.text = restoredSelectedApkText
        }
        if (restoredScanLogContent != null) {
            scanLogContent = restoredScanLogContent
        }
        loadProjectMetadata(restoreConfirmation = true)
        observeApkScan()
        if (savedInstanceState?.getBoolean("scan_log_open") == true && scanLogFragment() == null) {
            showScanLogDialog()
        }
    }

    /** Loads local-only project metadata; optionally restores the confirmed source locale. */
    private fun loadProjectMetadata(restoreConfirmation: Boolean = false) {
        lifecycleScope.launch {
            val metadata = runCatching { projectMetadataRepository.get() }.getOrNull() ?: return@launch
            storedSourceLocale = metadata.sourceLocale.takeIf { metadata.sourceLocaleConfirmed }
            if (restoreConfirmation && confirmedSourceLocale == null) {
                confirmedSourceLocale = storedSourceLocale
            }
        }
    }

    private fun startApkInspection(uri: Uri, isRecovery: Boolean = false) {
        if (isRecovery) {
            resetApkUi(clearScanLog = false)
            selectedApkText.text = scanStatePreferences.getString(KEY_SCAN_DISPLAY_TEXT, null)
                ?: getString(R.string.no_apk_selected)
        } else {
            scanStatePreferences.edit()
                .putString(KEY_SCAN_URI, uri.toString())
                .putString(KEY_SCAN_DISPLAY_TEXT, selectedApkText.text.toString())
                .remove(KEY_RECOVERY_WORK_ID)
                .apply()
        }
        scanRestoredFromState = false
        apkUiFailed = false
        apkUiFinished = false
        if (!isRecovery) resetStepTiming()
        apkSummaryText.setText(R.string.apk_scan_in_progress)
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        apkProgressBar.visibility = View.VISIBLE
        apkStepsContainer.visibility = View.VISIBLE
        Diagnostics.info("scan", "APK taraması başladı", "yeniden başlatma: $isRecovery")
        showApkStep(ApkArchiveInspector.InspectionStep.ARCHIVE)
        showScanLogDialog()

        val request = OneTimeWorkRequestBuilder<ApkScanWorker>()
            .setInputData(Data.Builder().putString(ApkScanWorker.KEY_URI, uri.toString()).build())
            .build()
        currentScanWorkId = request.id
        if (isRecovery) {
            scanStatePreferences.edit()
                .putString(KEY_RECOVERY_WORK_ID, request.id.toString())
                .apply()
        }
        workManager.enqueueUniqueWork(
            ApkScanWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun recoverScanIfNeeded(workId: UUID): Boolean {
        val uriString = scanStatePreferences.getString(KEY_SCAN_URI, null) ?: return false
        if (!ScanRecoveryPolicy.shouldRecover(
                scanRestoredFromState,
                scanStatePreferences.getString(KEY_RECOVERY_WORK_ID, null),
                workId
            )
        ) {
            return false
        }
        startApkInspection(Uri.parse(uriString), isRecovery = true)
        return true
    }

    /** Observes the unique scan work so progress and results survive recreation. */
    private fun observeApkScan() {
        workManager.getWorkInfosForUniqueWorkLiveData(ApkScanWorker.UNIQUE_WORK_NAME)
            .observe(this) { workInfos ->
                val items = workInfos.map { work ->
                    ApkScanWorkItem(work.id, ApkScanWorkState.valueOf(work.state.name))
                }
                val selectedId = ApkScanWorkSelector.select(items, currentScanWorkId) ?: return@observe
                currentScanWorkId = selectedId
                val workInfo = workInfos.first { it.id == selectedId }
                when (workInfo.state) {
                    WorkInfo.State.RUNNING -> {
                        val stepName = workInfo.progress.getString(ApkScanWorker.KEY_STEP)
                        val step = stepName?.let {
                            runCatching { ApkArchiveInspector.InspectionStep.valueOf(it) }.getOrNull()
                        }
                        if (step != null) showApkStep(step)
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val report = ApkScanResultHolder.reportFor(selectedId)
                        if (report == null) {
                            if (!recoverScanIfNeeded(selectedId)) {
                                currentStepIndex = stepLabels.lastIndex
                                showApkError(getString(R.string.apk_scan_result_lost))
                            }
                        } else if (report.isLikelyApk) {
                            showApkSuccess(report)
                        } else {
                            currentStepIndex = stepLabels.lastIndex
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
        apkStepsContainer.visibility = View.VISIBLE
        apkProgressBar.visibility = View.VISIBLE
        val activeIndex = when (step) {
            ApkArchiveInspector.InspectionStep.ARCHIVE -> 0
            ApkArchiveInspector.InspectionStep.METADATA -> 1
            ApkArchiveInspector.InspectionStep.RESOURCES -> 2
            ApkArchiveInspector.InspectionStep.COMPLETE -> 3
        }
        if (currentStepIndex != activeIndex || stepStartedAt[activeIndex] < 0) {
            Diagnostics.debug("scan", "Adım: ${stepLabels[activeIndex].text}")
        }
        currentStepIndex = activeIndex
        if (stepStartedAt[activeIndex] < 0) stepStartedAt[activeIndex] = SystemClock.elapsedRealtime()
        if (scanStartedWallMillis == 0L) scanStartedWallMillis = System.currentTimeMillis()
        cancelStepAnimations()
        stepLabels.forEachIndexed { index, label ->
            val color = when {
                index < activeIndex -> getColor(R.color.revanss_success)
                index == activeIndex -> getColor(R.color.revanss_accent)
                else -> getColor(R.color.revanss_pending)
            }
            label.alpha = 1f
            label.setTextColor(color)
            label.setTypeface(Typeface.DEFAULT, if (index == activeIndex) Typeface.BOLD else Typeface.NORMAL)
            stepIndicators[index].alpha = 1f
            stepIndicators[index].setTextColor(color)
            stepIndicators[index].setText(
                if (index < activeIndex) getString(R.string.step_done) else getString(R.string.step_indicator)
            )
        }
        apkSummaryText.text = getString(
            R.string.apk_step_progress, activeIndex + 1, stepLabels[activeIndex].text
        )
        renderStepLog(activeIndex, finished = false)
        val labelPulse = ObjectAnimator.ofFloat(stepLabels[activeIndex], View.ALPHA, 0.45f, 1f).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val indicatorPulse = ObjectAnimator.ofPropertyValuesHolder(
            stepIndicators[activeIndex],
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1.2f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1.2f)
        ).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val animator = AnimatorSet().apply { playTogether(labelPulse, indicatorPulse) }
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
            label.setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
        }
        stepIndicators.forEachIndexed { index, indicator ->
            indicator.alpha = 1f
            indicator.setTextColor(getColor(R.color.revanss_success))
            indicator.setText(R.string.step_done)
            indicator.scaleX = 0.4f
            indicator.scaleY = 0.4f
            indicator.animate()
                .scaleX(1f).scaleY(1f)
                .setStartDelay(index * 90L)
                .setDuration(380L)
                .setInterpolator(OvershootInterpolator(2f))
                .start()
        }
        stepFinishedAt = SystemClock.elapsedRealtime()
        renderStepLog(activeIndex = stepLabels.size, finished = true)
    }

    /** Human-readable per-step log: every step with its visible state. */
    private fun renderStepLog(activeIndex: Int, finished: Boolean, errorMessage: String? = null) {
        val report = lastScanReport
        val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        scanLogContent = buildString {
            if (scanStartedWallMillis > 0L) {
                append(getString(R.string.log_started, timeFormat.format(Date(scanStartedWallMillis))))
                append("\n\n")
            }
            stepLabels.forEachIndexed { index, label ->
                val done = finished || index < activeIndex
                val failedHere = index == activeIndex && errorMessage != null
                val marker = when {
                    done -> getString(R.string.step_done)
                    failedHere -> "✗"
                    index == activeIndex -> "▶"
                    else -> "○"
                }
                val status = when {
                    done -> getString(R.string.step_status_done)
                    failedHere -> errorMessage?.lineSequence()?.firstOrNull().orEmpty()
                    index == activeIndex -> getString(R.string.step_status_running)
                    else -> getString(R.string.step_status_pending)
                }
                val duration = stepDurationMillis(index, activeIndex, finished, errorMessage != null)
                append(marker).append(' ').append(index + 1).append("  ")
                append(label.text.toString().padEnd(LOG_LABEL_WIDTH))
                append(' ').append(status)
                if (duration != null) append(" · ").append(getString(R.string.log_duration, formatSeconds(duration)))
                append('\n')
                if (done && report != null) {
                    stepDetail(index, report)?.let { detail ->
                        append("     ").append(detail).append('\n')
                    }
                }
            }
            if (finished) {
                append('\n')
                append(getString(R.string.step_scan_complete))
                stepStartedAt.firstOrNull { it >= 0L }?.let { first ->
                    append(' ').append(getString(R.string.log_total, formatSeconds(stepFinishedAt - first)))
                }
            }
            if (errorMessage != null) {
                append('\n')
                append(getString(R.string.log_failed)).append('\n')
                append(errorMessage).append('\n')
                append(getString(R.string.log_failed_hint))
            }
        }.trimEnd()
        scanLogFragment()?.updateLog(scanLogContent)
    }

    /** Time a step took: until the next observed step, or until the scan ended. Null when unknown. */
    private fun stepDurationMillis(index: Int, activeIndex: Int, finished: Boolean, failed: Boolean): Long? {
        val start = stepStartedAt[index]
        if (start < 0L) return null
        val nextStart = stepStartedAt.getOrElse(index + 1) { -1L }
        val end = when {
            nextStart >= 0L -> nextStart
            finished || index < activeIndex -> stepFinishedAt
            failed && index == activeIndex -> stepFinishedAt
            else -> -1L
        }
        return if (end >= start) end - start else null
    }

    /** What a finished step found, from the completed report. */
    private fun stepDetail(index: Int, report: ApkArchiveInspector.Report): String? = when (index) {
        0 -> getString(
            R.string.log_detail_archive,
            report.entryCount,
            report.totalUncompressedBytes / (1024 * 1024),
            report.sha256.take(12)
        )
        1 -> report.manifestMetadata?.let { metadata ->
            getString(
                R.string.log_detail_manifest,
                metadata.packageName ?: getString(R.string.apk_summary_unknown),
                metadata.versionName ?: metadata.versionCode?.toString() ?: getString(R.string.apk_summary_unknown),
                report.dexFiles.size
            )
        } ?: if (report.hasManifest) {
            getString(R.string.log_detail_dex, report.dexFiles.size)
        } else {
            getString(R.string.log_detail_manifest_missing)
        }
        2 -> report.resourceTableReport?.let { table ->
            getString(R.string.log_detail_resources, table.resourceCount, table.stringValueCount, report.assetFiles.size)
        } ?: getString(R.string.log_detail_no_resources, report.assetFiles.size)
        3 -> if (report.warnings.isEmpty()) {
            getString(R.string.log_detail_report_ok)
        } else {
            getString(R.string.log_detail_report_warnings, report.warnings.size)
        }
        else -> null
    }

    private fun formatSeconds(millis: Long): String =
        String.format(Locale.getDefault(), "%.1f", millis / 1000.0)

    private fun resetStepTiming() {
        stepStartedAt.fill(-1L)
        stepFinishedAt = -1L
        scanStartedWallMillis = 0L
    }

    private fun scanLogFragment(): ScanLogDialogFragment? =
        supportFragmentManager.findFragmentByTag(SCAN_LOG_TAG) as? ScanLogDialogFragment

    private fun showScanLogDialog() {
        val existing = scanLogFragment()
        if (existing != null) {
            existing.updateLog(scanLogContent)
            return
        }
        ScanLogDialogFragment.newInstance(scanLogContent)
            .show(supportFragmentManager, SCAN_LOG_TAG)
    }

    private fun showApkSuccess(report: ApkArchiveInspector.Report) {
        if (apkUiFailed) return
        scanRestoredFromState = false
        val reportChanged = lastScanReport?.sha256 != report.sha256
        lastScanReport = report
        if (reportChanged && mainViewModel.patchReportSha != report.sha256) {
            pendingExports.clear()
            mainViewModel.patchReportSha = null
            mainViewModel.patchSummary = null
            patchExported = false
        }
        findViewById<Button>(R.id.preparePatchButton).isEnabled = true
        findViewById<Button>(R.id.importScanTmButton).isEnabled = true
        findViewById<Button>(R.id.exportPatchButton).isEnabled = pendingExports.isNotEmpty()
        refreshNextStep()
        runQaFindings(report)
        apkStepsContainer.visibility = View.VISIBLE
        completeApkSteps()
        apkSummaryText.setTextColor(getColor(R.color.revanss_success))
        apkSummaryText.setText(R.string.apk_analysis_done)
        Diagnostics.info(
            "scan",
            "APK analizi tamamlandı",
            "${report.entryCount} girdi · ${report.dexFiles.size} DEX · ${report.assetFiles.size} varlık · " +
                "${report.warnings.size} uyarı · paket ${report.manifestMetadata?.packageName ?: "-"}"
        )
        showResultTiles(report)
        resultDetailsText.text = buildApkDetails(report)
        resultDetailsText.visibility = View.VISIBLE
        lifecycleScope.launch {
            runCatching { projectMetadataRepository.recordScanSummary(selectedApkText.text.toString()) }
            loadProjectMetadata()
        }
        // A fresh scan feeds translation memory automatically; repeated scans are idempotent (INSERT IGNORE).
        if (reportChanged) {
            Diagnostics.info("tm", "Tarama bitti, TM otomatik içe aktarılıyor")
            importScanToTm()
        }
    }

    private fun showApkError(message: String) {
        apkUiFailed = true
        apkUiFinished = true
        cancelStepAnimations()
        apkStepsContainer.visibility = View.VISIBLE
        apkProgressBar.visibility = View.GONE
        stepLabels.forEachIndexed { index, label ->
            val color = when {
                index == currentStepIndex -> getColor(R.color.revanss_error)
                index < currentStepIndex -> getColor(R.color.revanss_success)
                else -> getColor(R.color.revanss_pending)
            }
            label.alpha = 1f
            label.setTextColor(color)
            label.setTypeface(Typeface.DEFAULT, if (index == currentStepIndex) Typeface.BOLD else Typeface.NORMAL)
        }
        stepIndicators.forEachIndexed { index, indicator ->
            val color = when {
                index == currentStepIndex -> getColor(R.color.revanss_error)
                index < currentStepIndex -> getColor(R.color.revanss_success)
                else -> getColor(R.color.revanss_pending)
            }
            indicator.alpha = 1f
            indicator.setTextColor(color)
            indicator.setText(
                when {
                    index == currentStepIndex -> "✗"
                    index < currentStepIndex -> getString(R.string.step_done)
                    else -> getString(R.string.step_indicator)
                }
            )
        }
        Diagnostics.error("scan", "APK taraması başarısız", message)
        apkSummaryText.text = getString(R.string.apk_scan_failed, message)
        apkSummaryText.setTextColor(getColor(R.color.revanss_error))
        hideResultTiles()
        stepFinishedAt = SystemClock.elapsedRealtime()
        renderStepLog(currentStepIndex, finished = false, errorMessage = message)
        showScanLogDialog()
    }

    private fun resetApkUi(clearScanLog: Boolean = true, clearScanState: Boolean = true) {
        apkUiFailed = false
        apkUiFinished = false
        if (clearScanState) {
            lastScanReport = null
            confirmedSourceLocale = null
            pendingExports.clear()
            mainViewModel.patchReportSha = null
            patchExported = false
            mainViewModel.patchSummary = null
        }
        qaFindingsText.setText(R.string.qa_findings_wait)
        if (clearScanLog) {
            scanLogContent = ""
            scanLogFragment()?.updateLog("")
        }
        currentStepIndex = 0
        if (clearScanState) {
            findViewById<Button>(R.id.preparePatchButton).isEnabled = false
            findViewById<Button>(R.id.importScanTmButton).isEnabled = false
            findViewById<Button>(R.id.exportPatchButton).isEnabled = false
            patchSummaryText.setText(R.string.patch_no_scan)
        } else {
            val hasReport = lastScanReport != null
            findViewById<Button>(R.id.preparePatchButton).isEnabled = hasReport
            findViewById<Button>(R.id.importScanTmButton).isEnabled = hasReport
            findViewById<Button>(R.id.exportPatchButton).isEnabled = pendingExports.isNotEmpty()
            patchSummaryText.text = mainViewModel.patchSummary ?: getString(R.string.patch_no_scan)
        }
        cancelStepAnimations()
        apkProgressBar.visibility = View.GONE
        apkStepsContainer.visibility = View.GONE
        refreshNextStep()
        selectedApkText.setText(R.string.no_apk_selected)
        apkSummaryText.setText(R.string.apk_ready)
        apkSummaryText.setTextColor(getColor(R.color.revanss_text_secondary))
        hideResultTiles()
        val pendingColor = getColor(R.color.revanss_pending)
        stepLabels.forEach { label ->
            label.alpha = 1f
            label.setTextColor(pendingColor)
        }
        stepIndicators.forEach { indicator ->
            indicator.alpha = 1f
            indicator.scaleX = 1f
            indicator.scaleY = 1f
            indicator.setTextColor(pendingColor)
        }
    }

    private fun cancelStepAnimations() {
        stepAnimators.values.forEach { it.cancel() }
        stepAnimators.clear()
    }

    private fun showResultTiles(report: ApkArchiveInspector.Report) {
        statEntriesValue.text = report.entryCount.toString()
        statSizeValue.text = (report.totalUncompressedBytes / (1024 * 1024)).toString()
        statDexValue.text = report.dexFiles.size.toString()
        statAssetsValue.text = report.assetFiles.size.toString()
        resultTilesContainer.visibility = View.VISIBLE
    }

    private fun hideResultTiles() {
        resultTilesContainer.visibility = View.GONE
        resultDetailsText.visibility = View.GONE
    }

    /** Details that the tiles do not show: hash, components, manifest facts and warnings. */
    private fun buildApkDetails(report: ApkArchiveInspector.Report): String = buildList {
        add(getString(R.string.apk_summary_hash, report.sha256))
        add(getString(
            R.string.apk_summary_components,
            present(report.hasManifest),
            present(report.hasResourceTable),
            present(report.hasClassesDex)
        ))
        report.resourceTableReport?.let { table ->
            add(getString(
                R.string.apk_summary_resource_entries,
                table.resourceCount,
                table.stringValueCount,
                table.complexEntryCount
            ))
        }
        report.manifestMetadata?.let { metadata ->
            add(getString(
                R.string.apk_summary_package,
                metadata.packageName ?: getString(R.string.apk_summary_unknown)
            ))
            add(getString(
                R.string.apk_summary_version,
                metadata.versionName ?: metadata.versionCode?.toString() ?: getString(R.string.apk_summary_unknown)
            ))
            add(getString(R.string.apk_summary_sdk, metadata.minSdk ?: "?", metadata.targetSdk ?: "?"))
            add(getString(
                R.string.apk_summary_label,
                metadata.applicationLabel ?: getString(R.string.apk_summary_not_declared)
            ))
            if (metadata.permissions.isNotEmpty()) {
                add(getString(R.string.apk_summary_permissions, metadata.permissions.joinToString()))
            }
        }
        addAll(report.warnings)
    }.joinToString("\n")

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
            promptSourceLocale(SourceLocaleAction.PREPARE_PATCH)
        } else {
            startPatchPreparation(report, locale)
        }
    }

    /** Original-locale metadata is only recorded after explicit user confirmation. */
    private fun importScanToTm() {
        Diagnostics.info("tm", "Taramadan TM içe aktarma istendi")
        val report = lastScanReport ?: run {
            Diagnostics.warn("tm", "TM içe aktarılamadı", "Tarama sonucu yok; önce bir APK tarayın")
            return
        }
        val tableReport = report.resourceTableReport ?: run {
            Diagnostics.warn("tm", "TM içe aktarılamadı", "Kaynak tablosu okunamadı")
            return
        }
        val sourceLocale = confirmedSourceLocale ?: run {
            promptSourceLocale(SourceLocaleAction.IMPORT_TM)
            return
        }
        if (sourceLocale.equals("tr", ignoreCase = true)) {
            Diagnostics.warn("tm", "TM içe aktarılamadı", "Kaynak dil tr; hedef dil ile aynı olamaz")
            Toast.makeText(this, getString(R.string.patch_no_translations), Toast.LENGTH_LONG).show()
            return
        }
        showStatusBusy("TM içe aktarılıyor…")
        lifecycleScope.launch {
            try {
                Diagnostics.info("tm", "TM adım 0: manifest başlıyor", "${report.dexStringReports.sumOf { it.report.strings.size }} DEX dizgisi")
                val manifest = withContext(Dispatchers.Default) {
                    ScanManifestMapper.fromArscAndDex(tableReport, report.dexStringReports, sourceLocale)
                }
                Diagnostics.info("tm", "TM adım 1: manifest hazır", "${manifest.resources.size} kaynak · ${manifest.sourceStrings.size} metin adayı")
                val mapped = withContext(Dispatchers.Default) {
                    ScanToTranslationMemoryMapper.map(manifest, sourceLocale, "tr")
                }
                Diagnostics.info("tm", "TM adım 2: eşleme tamam", "${mapped.segments.size} segment")
                val inserted = withContext(Dispatchers.IO) { tmRepository.addAllIfAbsent(mapped.segments) }
                Diagnostics.info("tm", "TM adım 3: veritabanı yazımı tamam", "${inserted.inserted} eklendi")
                val summary = "${inserted.inserted} eklendi · ${inserted.skipped} atlandı · " +
                    "${mapped.resourceSegments} kaynak · ${mapped.hardcodedSegments} metin adayı"
                if (mapped.segments.isEmpty()) {
                    Diagnostics.warn("tm", "TM içe aktarma: aday bulunamadı", summary)
                } else {
                    Diagnostics.info("tm", "TM içe aktarma tamamlandı", summary)
                }
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.patch_scan_imported, inserted.inserted, inserted.skipped),
                    Toast.LENGTH_LONG
                ).show()
                stopStatusBusy("TM: ${inserted.inserted} segment eklendi")
                if (inserted.inserted > 0) runAutoTranslation(sourceLocale)
            } catch (cancelled: CancellationException) {
                stopStatusBusy("TM içe aktarma iptal edildi")
                Diagnostics.warn("tm", "TM içe aktarma iptal edildi")
                throw cancelled
            } catch (error: Exception) {
                stopStatusBusy("TM içe aktarma hatası")
                // Failures must reach the diagnostics log, not only a transient toast.
                Diagnostics.error(
                    "tm",
                    "TM içe aktarma hatası",
                    (error.message ?: error.javaClass.simpleName)
                )
                Toast.makeText(this@MainActivity, error.message ?: getString(R.string.unknown_error), Toast.LENGTH_LONG).show()
            }
        }
    }

    private var statusPulse: android.animation.ObjectAnimator? = null

    /** Shows a live status line for background work, pulsing so it reads as in progress. */
    private fun showStatusBusy(text: String) {
        patchSummaryText.text = text
        if (statusPulse == null) {
            statusPulse = android.animation.ObjectAnimator.ofFloat(patchSummaryText, View.ALPHA, 0.35f, 1f).apply {
                duration = 800L
                repeatCount = android.animation.ObjectAnimator.INFINITE
                repeatMode = android.animation.ObjectAnimator.REVERSE
                start()
            }
        }
    }

    /** Ends the live status with a final message and stops the pulse. */
    private fun stopStatusBusy(text: String) {
        statusPulse?.cancel()
        statusPulse = null
        patchSummaryText.alpha = 1f
        patchSummaryText.text = text
    }

    /** Translates new drafts with the saved provider and approves only QA-clean results. */
    private suspend fun runAutoTranslation(sourceLocale: String) {
        try {
            val prefs = getSharedPreferences(ProviderConfig.PREFS_NAME, MODE_PRIVATE)
            val preset = AIProviderPreset.fromId(
                prefs.getString(ProviderConfig.PREF_PRESET, AIProviderPreset.OPENROUTER.id)
            )
            val model = ProviderConfig.readModel(prefs, preset)
            val key = withContext(Dispatchers.IO) {
                SecureKeyStore(this@MainActivity).readSecret(ProviderConfig.apiKeyStorageKey(preset))
            }
            if (model.isBlank() || key == null) {
                Diagnostics.warn("tm", "Otomatik çeviri atlandı", "Sağlayıcı anahtarı veya modeli yok")
                return
            }
            Diagnostics.info("tm", "Otomatik çeviri başlıyor", "en fazla ${AutoTranslation.LIMIT_PER_RUN} taslak")
            showStatusBusy("Otomatik çeviri başlıyor…")
            val summary = AutoTranslation.translateAndApprove(
                repository = tmRepository,
                sourceLocale = sourceLocale,
                targetLocale = "tr",
                provider = OpenRouterTranslationProvider(key, model, preset = preset),
                onProgress = { done, total ->
                    runOnUiThread { showStatusBusy("Otomatik çeviri: $done / $total") }
                }
            )
            stopStatusBusy(
                if (summary.aborted) {
                    "Otomatik çeviri durduruldu: kalite düşük (${summary.approved} onaylandı)"
                } else {
                    "Otomatik çeviri bitti: ${summary.approved} onaylandı, ${summary.failed} başarısız"
                }
            )
            val rate = summary.pilotPassRate?.let { "%.0f%%".format(it * 100) } ?: "-"
            if (summary.aborted) {
                Diagnostics.warn(
                    "tm",
                    "Otomatik çeviri durduruldu: pilot kalite düşük",
                    "pilot başarı $rate · ${summary.attempted} denendi · ${summary.approved} onaylandı"
                )
            } else {
                Diagnostics.info(
                    "tm",
                    "Otomatik çeviri tamamlandı",
                    "pilot başarı $rate · ${summary.attempted} denendi · ${summary.translated} çevrildi · " +
                        "${summary.approved} onaylandı · ${summary.failed} başarısız"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Diagnostics.error("tm", "Otomatik çeviri hatası", error.message ?: error.javaClass.simpleName)
        }
    }

    private fun promptSourceLocale(action: SourceLocaleAction) {
        if (supportFragmentManager.findFragmentByTag(SourceLocaleDialogFragment.TAG) != null) return
        SourceLocaleDialogFragment.newInstance(storedSourceLocale, action)
            .show(supportFragmentManager, SourceLocaleDialogFragment.TAG)
    }

    private fun startPatchPreparation(report: ApkArchiveInspector.Report, sourceLocale: String) {
        Diagnostics.info("patch", "Çeviri yaması hazırlanıyor", "kaynak dil $sourceLocale · ${report.entryCount} girdi")
        val tableReport = report.resourceTableReport ?: run {
            Diagnostics.warn("patch", "Kaynak tablosu okunamadı; yama hazırlanamadı")
            return
        }
        lifecycleScope.launch {
            try {
                Diagnostics.info("patch", "Yama adım 0: manifest başlıyor", "${report.dexStringReports.sumOf { it.report.strings.size }} DEX dizgisi")
                val manifest = withContext(Dispatchers.Default) {
                    ScanManifestMapper.fromArscAndDex(tableReport, report.dexStringReports, sourceLocale)
                }
                Diagnostics.info("patch", "Yama adım 1: manifest hazır", "${manifest.resources.size} kaynak")
                val segments = withContext(Dispatchers.IO) { tmRepository.listApprovedForTarget("tr") }
                Diagnostics.info("patch", "Yama adım 2: onaylı TM okundu", "${segments.size} segment")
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
                    Diagnostics.info(
                        "patch",
                        "Yama hazır",
                        "${plan.readyEntries.size} çeviri · ${merge.added.size} eklenen · ${merge.updated.size} güncellenen"
                    )
                    pendingExports.clear()
                    mainViewModel.patchReportSha = report.sha256
                    pendingExports.addLast("revanss-values-tr.xml" to merge.mergedXml)
                    pendingExports.addLast("locale_config.xml" to plan.localeConfigXml)
                    pendingExports.addLast("revanss-patch-metadata.json" to patchMetadataJson(plan, merge, sourceLocale))
                    merge.backupXml?.let { pendingExports.addLast("revanss-values-tr-backup.xml" to it) }
                    findViewById<Button>(R.id.exportPatchButton).isEnabled = true
                    patchExported = false
                    refreshNextStep()
                    patchSummaryText.text = getString(
                        R.string.patch_ready,
                        plan.readyEntries.size,
                        merge.added.size,
                        merge.updated.size
                    )
                } else {
                    val reason = if (plan.findings.isEmpty()) {
                        "TM'de onaylı çeviri yok (${segments.size} segment). Önce çeviri yapın veya TM içe aktarın."
                    } else {
                        plan.findings.joinToString("; ") { it.message }
                    }
                    Diagnostics.warn("patch", "Yama hazırlanamadı", reason)
                    findViewById<Button>(R.id.exportPatchButton).isEnabled = false
                    pendingExports.clear()
                    mainViewModel.patchReportSha = null
                    refreshNextStep()
                    patchSummaryText.text = if (plan.findings.isEmpty()) {
                        getString(R.string.patch_no_translations)
                    } else {
                        plan.findings.joinToString("\n") { "${it.severity}: ${it.message}" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Diagnostics.error("patch", "Yama hazırlama hatası", error.message ?: error.javaClass.simpleName)
                findViewById<Button>(R.id.exportPatchButton).isEnabled = false
                pendingExports.clear()
                mainViewModel.patchReportSha = null
                refreshNextStep()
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

    override fun onSaveInstanceState(outState: Bundle) {
        mainViewModel.patchSummary = patchSummaryText.text.toString()
        outState.putString("scan_work_id", currentScanWorkId?.toString())
        outState.putString("selected_apk_text", selectedApkText.text.toString())
        outState.putString("scan_log_content", scanLogContent)
        outState.putBoolean("scan_log_open", scanLogFragment()?.isVisible == true)
        super.onSaveInstanceState(outState)
    }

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

    private companion object {
        const val SCAN_LOG_TAG = "scan_log"
        const val SCAN_STATE_PREFS = "apk_scan_state"
        const val KEY_SCAN_URI = "uri"
        const val KEY_SCAN_DISPLAY_TEXT = "display_text"
        const val KEY_RECOVERY_WORK_ID = "recovery_work_id"
        const val LOG_LABEL_WIDTH = 18
        const val UI_PREFS = "revanss_ui"
        const val KEY_FOLDER_URI = "work_folder_uri"
        const val KEY_FOLDER_NAME = "work_folder_name"
    }
}
