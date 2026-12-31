package com.revanss.app

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.AIProviderPreset
import com.revanss.app.analysis.BatchTranslationCoordinator
import com.revanss.app.analysis.OpenRouterTranslationProvider
import com.revanss.app.analysis.ProviderConfig
import com.revanss.app.analysis.SecureKeyStore
import com.revanss.app.analysis.TranslationProvider
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryEngine
import com.revanss.app.analysis.TranslationMemoryRepository
import com.revanss.app.analysis.TmxCodec
import com.revanss.app.analysis.XliffCodec
import com.revanss.app.analysis.Xliff2Codec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

class TranslationMemoryActivity : ComponentActivity() {
    private enum class ExportFormat { TMX, XLIFF, XLIFF2 }

    private data class PendingExport(val format: ExportFormat, val xml: String)

    private var pendingImport: List<TranslationMemoryEngine.Segment> = emptyList()
    private var pendingExport: PendingExport? = null
    private var pendingImportFormat: String = "TMX"
    private lateinit var confirmImportButton: Button

    private val importTmxLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) previewTmxImport(uri)
    }
    private val exportTmxLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-tmx+xml")
    ) { uri ->
        if (uri != null) writeTmxExport(uri) else clearPendingExport(ExportFormat.TMX)
    }
    private val importXliffLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) previewXliffImport(uri)
    }
    private val exportXliffLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/xliff+xml")
    ) { uri ->
        if (uri != null) writeXliffExport(uri) else clearPendingExport(ExportFormat.XLIFF)
    }
    private val importXliff2Launcher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) previewXliff2Import(uri)
    }
    private val exportXliff2Launcher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/xliff+xml")
    ) { uri ->
        if (uri != null) writeXliff2Export(uri) else clearPendingExport(ExportFormat.XLIFF2)
    }
    private lateinit var repository: TranslationMemoryRepository
    private lateinit var sourceLocale: EditText
    private lateinit var targetLocale: EditText
    private lateinit var sourceText: EditText
    private lateinit var targetText: EditText
    private lateinit var resourceId: EditText
    private lateinit var resultText: TextView
    private lateinit var segmentsContainer: LinearLayout
    private lateinit var saveSegmentButton: Button
    private lateinit var cancelEditButton: Button
    private var editingSegment: TranslationMemoryEngine.Segment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = TranslationMemoryRepository(
            TranslationMemoryDatabase.getInstance(applicationContext).translationMemoryDao()
        )
        buildScreen()
        refreshSegments()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = getString(R.string.tm_title)
            textSize = 24f
            setTextColor(getColor(R.color.revanss_primary))
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.tm_description)
            textSize = 14f
        })

        sourceLocale = field(root, R.string.tm_source_locale, "en")
        targetLocale = field(root, R.string.tm_target_locale, "tr")
        sourceText = field(root, R.string.tm_source_text, "")
        targetText = field(root, R.string.tm_target_text, "")
        resourceId = field(root, R.string.tm_resource_id, "")
        sourceText.minLines = 2
        targetText.minLines = 2

        saveSegmentButton = Button(this).apply {
            text = getString(R.string.tm_save_draft)
            setOnClickListener { saveSegment() }
        }
        root.addView(saveSegmentButton)
        cancelEditButton = Button(this).apply {
            text = getString(R.string.tm_cancel_edit)
            visibility = ViewGroup.GONE
            setOnClickListener { resetEditor() }
        }
        root.addView(cancelEditButton)
        root.addView(Button(this).apply {
            text = getString(R.string.tm_find_matches)
            setOnClickListener { findMatches() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_translate_drafts)
            setOnClickListener { translateBlankDrafts() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_refresh)
            setOnClickListener { refreshSegments() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_import_tmx)
            setOnClickListener {
                importTmxLauncher.launch(arrayOf("application/xml", "text/xml", "application/x-tmx+xml", "application/octet-stream"))
            }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_export_tmx)
            setOnClickListener { prepareTmxExport() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_import_xliff)
            setOnClickListener { importXliffLauncher.launch(arrayOf("application/xliff+xml", "application/xml", "text/xml", "application/octet-stream")) }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_export_xliff)
            setOnClickListener { prepareXliffExport() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_import_xliff2)
            setOnClickListener { importXliff2Launcher.launch(arrayOf("application/xliff+xml", "application/xml", "text/xml", "application/octet-stream")) }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_export_xliff2)
            setOnClickListener { prepareXliff2Export() }
        })
        confirmImportButton = Button(this).apply {
            text = getString(R.string.tm_confirm_import)
            visibility = ViewGroup.GONE
            setOnClickListener { confirmPendingImport() }
        }
        root.addView(confirmImportButton)

        resultText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(12), 0, dp(12))
            contentDescription = getString(R.string.tm_results)
        }
        root.addView(resultText)
        root.addView(TextView(this).apply {
            text = getString(R.string.tm_saved_segments)
            textSize = 18f
            setPadding(0, dp(12), 0, dp(8))
        })
        segmentsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(segmentsContainer)
    }

    private fun field(parent: LinearLayout, labelId: Int, initial: String): EditText {
        parent.addView(TextView(this).apply {
            text = getString(labelId)
            textSize = 14f
            setPadding(0, dp(10), 0, dp(4))
        })
        return EditText(this).also { input ->
            input.setText(initial)
            input.textSize = 16f
            input.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            parent.addView(input)
        }
    }

    private fun saveSegment() {
        val source = sourceText.text.toString()
        val target = targetText.text.toString()
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        val resource = resourceId.text.toString().trim()
        if (source.isBlank() || from.isBlank() || to.isBlank()) {
            message(getString(R.string.tm_required_fields))
            return
        }
        val existing = editingSegment
        val sourceChanged = existing == null ||
            existing.sourceText != source || existing.sourceLocale != from
        val segment = if (existing == null) {
            TranslationMemoryEngine.Segment(
                id = UUID.randomUUID().toString(),
                sourceLocale = from,
                targetLocale = to,
                sourceText = source,
                targetText = target,
                resourceId = resource,
                contextKey = resource,
                status = TranslationMemoryEngine.Status.DRAFT,
                provenance = "MANUAL",
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        } else {
            existing.copy(
                sourceLocale = from,
                targetLocale = to,
                sourceText = source,
                targetText = target,
                resourceId = resource,
                contextKey = if (existing.contextKey == existing.resourceId) resource else existing.contextKey,
                placeholderSignature = if (sourceChanged) {
                    TranslationMemoryEngine.placeholderSignature(source)
                } else {
                    existing.placeholderSignature
                },
                markupSignature = if (sourceChanged) {
                    TranslationMemoryEngine.markupSignature(source)
                } else {
                    existing.markupSignature
                },
                sourceHash = TranslationMemoryEngine.fingerprint(from, source),
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        }
        lifecycleScope.launch {
            val result = if (existing == null) {
                runCatchingCancellable {
                    repository.add(segment)
                    true
                }
            } else {
                runCatchingCancellable { repository.update(segment) }
            }
            result.onSuccess { updated ->
                if (existing != null && !updated) {
                    message(getString(R.string.tm_save_failed, getString(R.string.tm_segment_not_found)))
                } else {
                    message(getString(if (existing == null) R.string.tm_saved_as_draft else R.string.tm_segment_updated))
                    resetEditor()
                    refreshSegments()
                }
            }.onFailure { message(getString(R.string.tm_save_failed, it.message ?: "")) }
        }
    }

    private fun startEditing(segment: TranslationMemoryEngine.Segment) {
        editingSegment = segment
        sourceLocale.setText(segment.sourceLocale)
        targetLocale.setText(segment.targetLocale)
        sourceText.setText(segment.sourceText)
        targetText.setText(segment.targetText)
        resourceId.setText(segment.resourceId)
        saveSegmentButton.setText(R.string.tm_save_changes)
        cancelEditButton.visibility = ViewGroup.VISIBLE
    }

    private fun resetEditor() {
        editingSegment = null
        saveSegmentButton.setText(R.string.tm_save_draft)
        cancelEditButton.visibility = ViewGroup.GONE
        sourceText.text.clear()
        targetText.text.clear()
        resourceId.text.clear()
    }

    private fun findMatches() {
        val source = sourceText.text.toString()
        if (source.isBlank()) {
            message(getString(R.string.tm_enter_source))
            return
        }
        val query = TranslationMemoryEngine.Query(
            sourceLocale = sourceLocale.text.toString().trim(),
            targetLocale = targetLocale.text.toString().trim(),
            sourceText = source,
            resourceId = resourceId.text.toString().trim(),
            contextKey = resourceId.text.toString().trim(),
            resourceKind = ""
        )
        lifecycleScope.launch {
            runCatchingCancellable { repository.findMatches(query) }
                .onSuccess { matches ->
                    resultText.text = if (matches.isEmpty()) getString(R.string.tm_no_matches)
                    else matches.joinToString("\n\n") { match ->
                        "${match.tier} · ${match.score}%\n${match.segment.sourceText}\n→ ${match.segment.targetText}\n${getString(R.string.tm_review_required)}"
                    }
                }
                .onFailure { message(getString(R.string.tm_search_failed, it.message ?: "")) }
        }
    }

    /** Sends blank drafts to the user-configured BYOK provider and stores results as drafts. */
    private fun translateBlankDrafts() {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val key = SecureKeyStore(this@TranslationMemoryActivity)
                    .readSecret(ProviderConfig.KEY_API_KEY)
                    ?: error(getString(R.string.tm_provider_not_configured))
                val model = getSharedPreferences(ProviderConfig.PREFS_NAME, MODE_PRIVATE)
                    .getString(ProviderConfig.PREF_MODEL, "").orEmpty()
                require(model.isNotBlank()) { getString(R.string.tm_provider_not_configured) }
                val drafts = repository.list(from, to).filter {
                    it.status == TranslationMemoryEngine.Status.DRAFT && it.targetText.isBlank()
                }
                require(drafts.isNotEmpty()) { getString(R.string.tm_no_blank_drafts) }
                val preset = AIProviderPreset.fromId(
                    getSharedPreferences(ProviderConfig.PREFS_NAME, MODE_PRIVATE)
                        .getString(ProviderConfig.PREF_PRESET, AIProviderPreset.OPENROUTER.id)
                )
                val coordinator = BatchTranslationCoordinator(
                    OpenRouterTranslationProvider(key, model, preset = preset)
                )
                val results = coordinator.translateBatch(drafts.map { draft ->
                    TranslationProvider.Request(
                        sourceText = draft.sourceText,
                        sourceLocale = draft.sourceLocale,
                        targetLocale = draft.targetLocale,
                        resourceId = draft.resourceId,
                        contextKey = draft.contextKey
                    )
                })
                var updated = 0
                var failed = 0
                results.forEachIndexed { index, result ->
                    val translated = result.result
                    if (result.outcome == BatchTranslationCoordinator.Outcome.SUCCESS && translated != null) {
                        repository.update(
                            drafts[index].copy(
                                targetText = translated.translatedText,
                                provenance = "PROVIDER:${translated.providerId}",
                                updatedAtEpochMillis = System.currentTimeMillis()
                            )
                        )
                        updated++
                    } else {
                        failed++
                    }
                }
                updated to failed
            }.onSuccess { (updated, failed) ->
                message(getString(R.string.tm_batch_translated, updated, failed))
                refreshSegments()
            }.onFailure { error ->
                message(getString(R.string.tm_batch_failed, error.message ?: ""))
            }
        }
    }

    private fun refreshSegments() {
        if (!::segmentsContainer.isInitialized) return
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable { repository.list(from, to) }
                .onSuccess { segments ->
                    segmentsContainer.removeAllViews()
                    if (segments.isEmpty()) {
                        segmentsContainer.addView(TextView(this@TranslationMemoryActivity).apply {
                            text = getString(R.string.tm_empty)
                        })
                    }
                    segments.forEach { segment -> renderSegment(segment) }
                }
                .onFailure { message(getString(R.string.tm_load_failed, it.message ?: "")) }
        }
    }

    private fun renderSegment(segment: TranslationMemoryEngine.Segment) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundResource(R.drawable.bg_card)
        }
        card.addView(TextView(this).apply {
            text = "${segment.sourceText}\n→ ${segment.targetText}\n${segment.status}"
            textSize = 14f
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = getString(R.string.tm_edit)
            setOnClickListener { startEditing(segment) }
        })
        if (segment.status != TranslationMemoryEngine.Status.APPROVED && segment.targetText.isNotBlank()) {
            actions.addView(Button(this).apply {
                text = getString(R.string.tm_approve)
                setOnClickListener { changeStatus(segment.id, TranslationMemoryEngine.Status.APPROVED) }
            })
        }
        if (segment.status == TranslationMemoryEngine.Status.APPROVED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.tm_revoke_approval)
                setOnClickListener { changeStatus(segment.id, TranslationMemoryEngine.Status.DRAFT) }
            })
        }
        if (segment.status != TranslationMemoryEngine.Status.REJECTED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.tm_reject)
                setOnClickListener { changeStatus(segment.id, TranslationMemoryEngine.Status.REJECTED) }
            })
        }
        actions.addView(Button(this).apply {
            text = getString(R.string.tm_delete)
            setOnClickListener { deleteSegment(segment.id) }
        })
        card.addView(actions)
        segmentsContainer.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
    }

    private fun changeStatus(id: String, status: TranslationMemoryEngine.Status) {
        lifecycleScope.launch {
            runCatchingCancellable { repository.setStatus(id, status) }
                .onSuccess {
                    val text = when (status) {
                        TranslationMemoryEngine.Status.APPROVED -> getString(R.string.tm_approved)
                        TranslationMemoryEngine.Status.REJECTED -> getString(R.string.tm_rejected)
                        else -> getString(R.string.tm_approval_revoked)
                    }
                    message(text)
                    refreshSegments()
                }
                .onFailure { message(getString(R.string.tm_status_failed, it.message ?: "")) }
        }
    }

    private fun deleteSegment(id: String) {
        lifecycleScope.launch {
            runCatchingCancellable { repository.remove(id) }
                .onSuccess { refreshSegments() }
                .onFailure { message(getString(R.string.tm_delete_failed, it.message ?: "")) }
        }
    }

    private fun previewTmxImport(uri: android.net.Uri) {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use(::readBoundedTmx)
                        ?: error("Could not open selected TMX document.")
                }
                withContext(Dispatchers.Default) {
                    TmxCodec.import(TmxCodec.decode(bytes), from, to)
                }
            }.onSuccess { result ->
                pendingImportFormat = "TMX"
                pendingImport = result.segments
                confirmImportButton.visibility = if (pendingImport.isNotEmpty()) ViewGroup.VISIBLE else ViewGroup.GONE
                val warningText = result.warnings.take(8).joinToString("\n")
                resultText.text = getString(
                    R.string.tm_tmx_preview,
                    result.segments.size,
                    result.skippedUnits,
                    warningText
                )
            }.onFailure { error ->
                pendingImport = emptyList()
                confirmImportButton.visibility = ViewGroup.GONE
                message(getString(R.string.tm_tmx_import_failed, error.message ?: ""))
            }
        }
    }

    private fun confirmPendingImport() {
        val batch = pendingImport
        if (batch.isEmpty()) return
        lifecycleScope.launch {
            runCatchingCancellable { repository.addAllIfAbsent(batch) }
                .onSuccess { result ->
                    pendingImport = emptyList()
                    confirmImportButton.visibility = ViewGroup.GONE
                    val base = getString(R.string.tm_imported_as_drafts, result.inserted, pendingImportFormat)
                    val skippedNote = if (result.skipped > 0) {
                        " " + getString(R.string.tm_import_skipped_existing, result.skipped)
                    } else {
                        ""
                    }
                    message(base + skippedNote)
                    refreshSegments()
                }
                .onFailure { message(getString(R.string.tm_import_failed, it.message ?: "")) }
        }
    }

    private fun previewXliffImport(uri: android.net.Uri) {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use(::readBoundedTmx)
                        ?: error("Could not open selected XLIFF document.")
                }
                withContext(Dispatchers.Default) {
                    XliffCodec.import(XliffCodec.decode(bytes), from, to)
                }
            }.onSuccess { result ->
                pendingImportFormat = "XLIFF 1.2"
                pendingImport = result.segments
                confirmImportButton.visibility = if (pendingImport.isNotEmpty()) ViewGroup.VISIBLE else ViewGroup.GONE
                resultText.text = getString(R.string.tm_xliff_preview, result.segments.size, result.skippedUnits,
                    result.warnings.take(8).joinToString("\n"))
            }.onFailure { error ->
                pendingImport = emptyList()
                confirmImportButton.visibility = ViewGroup.GONE
                message(getString(R.string.tm_import_failed, error.message ?: ""))
            }
        }
    }

    private fun previewXliff2Import(uri: android.net.Uri) {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val bytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use(::readBoundedTmx)
                        ?: error("Could not open selected XLIFF 2.x document.")
                }
                withContext(Dispatchers.Default) {
                    Xliff2Codec.import(Xliff2Codec.decode(bytes), from, to)
                }
            }.onSuccess { result ->
                pendingImportFormat = "XLIFF 2.x"
                pendingImport = result.segments
                confirmImportButton.visibility = if (pendingImport.isNotEmpty()) ViewGroup.VISIBLE else ViewGroup.GONE
                resultText.text = getString(R.string.tm_xliff_preview, result.segments.size, result.skippedUnits,
                    result.warnings.take(8).joinToString("\n"))
            }.onFailure { error ->
                pendingImport = emptyList()
                confirmImportButton.visibility = ViewGroup.GONE
                message(getString(R.string.tm_import_failed, error.message ?: ""))
            }
        }
    }

    private fun prepareXliff2Export() {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val segments = repository.list(from, to)
                require(segments.any { it.status == TranslationMemoryEngine.Status.APPROVED }) {
                    getString(R.string.tm_tmx_no_approved)
                }
                pendingExport = PendingExport(ExportFormat.XLIFF2, withContext(Dispatchers.Default) {
                    Xliff2Codec.export(segments, from, to)
                })
                exportXliff2Launcher.launch("revanss-translation-memory-2.xliff")
            }.onFailure { message(getString(R.string.tm_export_failed, it.message ?: "")) }
        }
    }

    private fun writeXliff2Export(uri: android.net.Uri) = writeExport(
        uri, ExportFormat.XLIFF2, R.string.tm_xliff2_exported, R.string.tm_export_failed,
        "Could not create selected XLIFF 2.x document."
    )

    private fun writeExport(
        uri: android.net.Uri,
        format: ExportFormat,
        successText: Int,
        failureText: Int,
        openError: String
    ) {
        val pending = pendingExport
        if (pending == null || pending.format != format) return
        pendingExport = null
        val xml = pending.xml
        lifecycleScope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { it.write(xml.toByteArray(Charsets.UTF_8)) }
                        ?: error(openError)
                }
            }.onSuccess { message(getString(successText)) }
                .onFailure { message(getString(failureText, it.message ?: "")) }
        }
    }

    private fun clearPendingExport(format: ExportFormat) {
        if (pendingExport?.format == format) pendingExport = null
    }

    private fun prepareXliffExport() {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val segments = repository.list(from, to)
                require(segments.any { it.status == TranslationMemoryEngine.Status.APPROVED }) {
                    getString(R.string.tm_tmx_no_approved)
                }
                pendingExport = PendingExport(ExportFormat.XLIFF, withContext(Dispatchers.Default) {
                    XliffCodec.export(segments, from, to)
                })
                exportXliffLauncher.launch("revanss-translation-memory.xliff")
            }.onFailure { message(getString(R.string.tm_export_failed, it.message ?: "")) }
        }
    }

    private fun writeXliffExport(uri: android.net.Uri) = writeExport(
        uri, ExportFormat.XLIFF, R.string.tm_xliff_exported, R.string.tm_export_failed,
        "Could not create selected XLIFF document."
    )

    private fun prepareTmxExport() {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable {
                val segments = repository.list(from, to)
                val approvedCount = segments.count { it.status == TranslationMemoryEngine.Status.APPROVED }
                require(approvedCount > 0) { getString(R.string.tm_tmx_no_approved) }
                pendingExport = PendingExport(ExportFormat.TMX, withContext(Dispatchers.Default) {
                    TmxCodec.export(segments, from, to)
                })
                exportTmxLauncher.launch("revanss-translation-memory.tmx")
            }.onFailure { message(getString(R.string.tm_tmx_export_failed, it.message ?: "")) }
        }
    }

    private fun writeTmxExport(uri: android.net.Uri) = writeExport(
        uri, ExportFormat.TMX, R.string.tm_tmx_exported, R.string.tm_tmx_export_failed,
        "Could not create selected TMX document."
    )

    private fun readBoundedTmx(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= 10 * 1024 * 1024) { "TMX document exceeds the 10 MiB limit." }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    /** Preserve coroutine cancellation instead of turning it into a user-visible operation failure. */
    private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }

    private fun message(value: String) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
