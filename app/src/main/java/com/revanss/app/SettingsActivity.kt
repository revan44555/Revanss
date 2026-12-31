package com.revanss.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.View
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.AIProviderPreset
import com.revanss.app.analysis.GlossaryDatabase
import com.revanss.app.analysis.GlossaryRepository
import com.revanss.app.analysis.OpenRouterTranslationProvider
import com.revanss.app.analysis.ProjectMetadataDatabase
import com.revanss.app.analysis.ProjectMetadataRepository
import com.revanss.app.analysis.ProviderConfig
import com.revanss.app.analysis.ProviderModel
import com.revanss.app.analysis.ProviderModelsClient
import com.revanss.app.analysis.SecureKeyStore
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryRepository
import com.revanss.app.analysis.TranslationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Central settings screen: project metadata and BYOK provider configuration. */
class SettingsActivity : ComponentActivity() {
    private lateinit var secureKeyStore: SecureKeyStore
    private lateinit var projectNameInput: EditText
    private lateinit var projectMetadataText: TextView
    private lateinit var apiKeyInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var providerPresetGroup: RadioGroup
    private lateinit var providerStatusText: TextView
    private lateinit var providerResultText: TextView
    private lateinit var advancedToggleButton: Button
    private lateinit var aboutCard: LinearLayout
    private lateinit var diagnosticsCard: LinearLayout
    private var advancedVisible = false
    private var providerLoadGeneration = 0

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

    private val glossaryRepository by lazy {
        GlossaryRepository(GlossaryDatabase.getInstance(applicationContext).glossaryDao())
    }

    private var pendingDiagnostics: String? = null

    private val diagnosticsFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingDiagnostics
        pendingDiagnostics = null
        if (uri == null || content == null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the selected file.")
                }
            }
            result.onSuccess { message(getString(R.string.settings_diagnostics_saved)) }
                .onFailure { error -> message(getString(R.string.settings_diagnostics_failed, error.message ?: "")) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        secureKeyStore = SecureKeyStore(applicationContext)
        ProviderConfig.migrateLegacyModel(preferences())

        projectNameInput = findViewById(R.id.projectNameInput)
        projectMetadataText = findViewById(R.id.projectMetadataText)
        apiKeyInput = findViewById(R.id.apiKeyInput)
        modelInput = findViewById(R.id.modelInput)
        providerPresetGroup = findViewById(R.id.providerPresetGroup)
        providerStatusText = findViewById(R.id.providerStatusText)
        providerResultText = findViewById(R.id.providerResultText)

        findViewById<Button>(R.id.saveProjectButton).setOnClickListener {
            lifecycleScope.launch {
                runCatchingCancellable {
                    projectMetadataRepository.saveProjectName(projectNameInput.text.toString())
                }.onSuccess {
                    Toast.makeText(this@SettingsActivity, getString(R.string.project_saved), Toast.LENGTH_LONG).show()
                    loadProjectMetadata()
                }.onFailure { error ->
                    message(getString(R.string.project_save_failed, error.message ?: ""))
                }
            }
        }
        findViewById<Button>(R.id.saveProviderButton).setOnClickListener { saveProviderSettings() }
        findViewById<Button>(R.id.testProviderButton).setOnClickListener { testTranslation() }
        findViewById<Button>(R.id.clearProviderButton).setOnClickListener { clearKey() }
        findViewById<Button>(R.id.copyDiagnosticsButton).setOnClickListener { copyDiagnostics() }
        findViewById<Button>(R.id.saveDiagnosticsButton).setOnClickListener { saveDiagnostics() }
        advancedToggleButton = findViewById(R.id.advancedToggleButton)
        aboutCard = findViewById(R.id.aboutCard)
        diagnosticsCard = findViewById(R.id.diagnosticsCard)
        advancedToggleButton.setOnClickListener { toggleAdvanced() }
        findViewById<Button>(R.id.fetchModelsButton).setOnClickListener { fetchModels() }

        providerPresetGroup.check(
            if (selectedPreset() == AIProviderPreset.NVIDIA) R.id.radioNvidia else R.id.radioOpenRouter
        )
        providerPresetGroup.setOnCheckedChangeListener { _, checkedId ->
            val preset = if (checkedId == R.id.radioNvidia) AIProviderPreset.NVIDIA else AIProviderPreset.OPENROUTER
            preferences().edit()
                .putString(ProviderConfig.PREF_PRESET, preset.id)
                .apply()
            modelInput.setText(ProviderConfig.readModel(preferences(), preset))
            providerResultText.text = ""
            loadStoredApiKey()
            refreshProviderStatus()
        }

        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        findViewById<TextView>(R.id.appVersionText).text = getString(R.string.settings_version, versionName)
        modelInput.setText(ProviderConfig.readModel(preferences(), selectedPreset()))
        loadStoredApiKey()
        loadProjectMetadata()
        refreshProviderStatus()
    }

    private fun loadProjectMetadata() {
        lifecycleScope.launch {
            val metadata = runCatching { projectMetadataRepository.get() }.getOrNull() ?: return@launch
            if (projectNameInput.text.toString() != metadata.projectName) {
                projectNameInput.setText(metadata.projectName)
            }
            projectMetadataText.text = buildString {
                append(
                    getString(
                        R.string.project_source_locale,
                        metadata.sourceLocale.takeIf { metadata.sourceLocaleConfirmed }
                            ?: getString(R.string.project_not_confirmed)
                    )
                )
                if (metadata.lastScanSummary.isNotBlank()) {
                    append('\n')
                    append(getString(R.string.project_last_scan, metadata.lastScanSummary))
                }
            }
        }
    }

    private fun saveProviderSettings() {
        val preset = selectedPreset()
        val key = apiKeyInput.text.toString().trim()
        val model = modelInput.text.toString().trim()
        if (key.isBlank() || model.isBlank()) {
            message(getString(R.string.provider_required_fields))
            return
        }
        if (model.any { it.isWhitespace() }) {
            message(getString(R.string.provider_model_invalid))
            return
        }
        lifecycleScope.launch {
            val result = runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    secureKeyStore.saveSecret(ProviderConfig.apiKeyStorageKey(preset), key)
                }
            }
            result.onSuccess {
                ProviderConfig.writeModel(preferences(), preset, model)
                if (selectedPreset() == preset) {
                    preferences().edit().putString(ProviderConfig.PREF_PRESET, preset.id).apply()
                    refreshProviderStatus()
                }
                message(getString(R.string.provider_saved))
            }.onFailure { error ->
                message(getString(R.string.provider_keystore_failed, error.message ?: ""))
            }
        }
    }

    private fun clearKey() {
        val preset = selectedPreset()
        try {
            secureKeyStore.deleteSecret(ProviderConfig.apiKeyStorageKey(preset))
        } catch (error: Exception) {
            message(getString(R.string.provider_keystore_failed, error.message ?: ""))
            return
        }
        apiKeyInput.text.clear()
        message(getString(R.string.provider_key_cleared))
        refreshProviderStatus()
    }

    /** Collects a shareable status summary. Never includes the API key value. */
    private suspend fun collectDiagnostics(): String {
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        val project = runCatching { projectMetadataRepository.get() }.getOrNull()
        val tmCount = runCatching { tmRepository.count() }.getOrNull()
        val glossaryCount = runCatching { glossaryRepository.count() }.getOrNull()
        val preset = selectedPreset()
        val model = ProviderConfig.readModel(preferences(), preset)
        return buildString {
            append("Revanss diagnostics\n")
            append("Version: ").append(version).append('\n')
            append("Provider: ").append(preset.displayName).append('\n')
            append("Model: ").append(model.ifBlank { "-" }).append('\n')
            val keyStored = runCatching {
                secureKeyStore.contains(ProviderConfig.apiKeyStorageKey(preset))
            }.getOrDefault(false)
            append("API key stored: ").append(keyStored).append('\n')
            append("Project name: ").append(project?.projectName?.ifBlank { "-" } ?: "-").append('\n')
            append("Source locale: ").append(project?.sourceLocale?.ifBlank { "-" } ?: "-").append('\n')
            append("Last scan: ").append(project?.lastScanSummary?.ifBlank { "-" } ?: "-").append('\n')
            append("TM segments: ").append(tmCount?.toString() ?: "-").append('\n')
            append("Glossary terms: ").append(glossaryCount?.toString() ?: "-").append('\n')
        }
    }

    private fun copyDiagnostics() {
        lifecycleScope.launch {
            runCatchingCancellable { collectDiagnostics() }
                .onSuccess { text ->
                    val clipboard = getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("revanss-diagnostics", text))
                    message(getString(R.string.settings_diagnostics_copied))
                }
                .onFailure { error -> message(getString(R.string.settings_diagnostics_failed, error.message ?: "")) }
        }
    }

    private fun saveDiagnostics() {
        lifecycleScope.launch {
            runCatchingCancellable { collectDiagnostics() }
                .onSuccess { text ->
                    pendingDiagnostics = text
                    diagnosticsFileLauncher.launch("revanss-diagnostics.txt")
                }
                .onFailure { error -> message(getString(R.string.settings_diagnostics_failed, error.message ?: "")) }
        }
    }

    private fun testTranslation() {
        val preset = selectedPreset()
        val enteredKey = apiKeyInput.text.toString().trim()
        val model = modelInput.text.toString().trim().ifBlank {
            ProviderConfig.readModel(preferences(), preset)
        }
        if (model.isBlank()) {
            message(getString(R.string.provider_not_configured))
            return
        }
        lifecycleScope.launch {
            runCatchingCancellable {
                val key = resolveApiKey(enteredKey, preset)
                if (key.isBlank()) error(getString(R.string.provider_not_configured))
                val provider = OpenRouterTranslationProvider(key, model, preset = preset)
                provider.translate(
                    TranslationProvider.Request(
                        sourceText = "Hello",
                        sourceLocale = "en",
                        targetLocale = "tr"
                    )
                )
            }.onSuccess { result ->
                providerResultText.text = getString(R.string.provider_test_success, result.translatedText)
            }.onFailure { error ->
                providerResultText.text = getString(R.string.provider_test_failed, error.message ?: "")
            }
        }
    }

    private fun toggleAdvanced() {
        advancedVisible = !advancedVisible
        val visibility = if (advancedVisible) View.VISIBLE else View.GONE
        aboutCard.visibility = visibility
        diagnosticsCard.visibility = visibility
        advancedToggleButton.setText(
            if (advancedVisible) R.string.settings_hide_advanced else R.string.settings_show_advanced
        )
    }

    private fun selectedPreset(): AIProviderPreset = AIProviderPreset.fromId(
        preferences().getString(ProviderConfig.PREF_PRESET, AIProviderPreset.OPENROUTER.id)
    )

    private fun fetchModels() {
        val preset = selectedPreset()
        val enteredKey = apiKeyInput.text.toString().trim()
        providerResultText.text = getString(R.string.settings_models_loading)
        lifecycleScope.launch {
            runCatchingCancellable {
                val key = resolveApiKey(enteredKey, preset)
                ProviderModelsClient(preset, key).listModels()
            }.onSuccess { models ->
                if (models.isEmpty()) {
                    providerResultText.text = getString(R.string.settings_models_empty)
                } else {
                    showModelPicker(models)
                }
            }.onFailure { error ->
                providerResultText.text = getString(R.string.provider_models_failed, error.message ?: "")
            }
        }
    }

    private data class ModelLabel(
        val model: ProviderModel,
        val capabilityLabel: String? = null
    ) {
        override fun toString(): String = buildString {
            if (model.isFree) append("FREE · ")
            capabilityLabel?.let { append(it).append(" · ") }
            append(model.name).append(" (").append(model.id).append(")")
        }
    }

    /** Searchable model picker; the adapter filter matches the label text. */
    private fun showModelPicker(models: List<ProviderModel>) {
        val items = models.map { model ->
            ModelLabel(
                model = model,
                capabilityLabel = if (model.supportsChat == null) {
                    getString(R.string.settings_model_chat_unverified)
                } else {
                    null
                }
            )
        }.toMutableList()
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
        val input = EditText(this).apply {
            hint = getString(R.string.settings_model_search)
            setText(modelInput.text.toString().trim())
            setSelection(text.length)
            textSize = 16f
        }
        val listView = ListView(this).apply {
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(this@SettingsActivity, 320)
            )
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.filter.filter(s)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = UiTheme.dp(this@SettingsActivity, 16)
            setPadding(padding, 0, padding, 0)
            addView(input)
            addView(listView)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_models_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        listView.setOnItemClickListener { _, _, position, _ ->
            val label = adapter.getItem(position) as ModelLabel
            modelInput.setText(label.model.id)
            providerResultText.text = if (label.model.supportsChat == null) {
                getString(R.string.settings_model_chat_unverified)
            } else {
                getString(R.string.settings_model_selected, label.model.id)
            }
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun refreshProviderStatus() {
        val preset = selectedPreset()
        val configured = runCatching {
            secureKeyStore.contains(ProviderConfig.apiKeyStorageKey(preset))
        }.getOrDefault(false)
        val model = ProviderConfig.readModel(preferences(), preset)
        providerStatusText.text = if (configured) {
            getString(R.string.provider_status_configured, model.ifBlank { "?" })
        } else {
            getString(R.string.provider_status_empty)
        }
    }

    private fun loadStoredApiKey() {
        val preset = selectedPreset()
        val generation = ++providerLoadGeneration
        apiKeyInput.text.clear()
        lifecycleScope.launch {
            val stored = withContext(Dispatchers.IO) {
                runCatching {
                    secureKeyStore.readSecret(ProviderConfig.apiKeyStorageKey(preset))
                }.getOrNull()
            }
            if (generation == providerLoadGeneration && selectedPreset() == preset && !stored.isNullOrBlank()) {
                apiKeyInput.setText(stored)
            }
        }
    }

    private suspend fun resolveApiKey(enteredKey: String, preset: AIProviderPreset): String {
        if (enteredKey.isNotBlank()) return enteredKey
        return withContext(Dispatchers.IO) {
            secureKeyStore.readSecret(ProviderConfig.apiKeyStorageKey(preset)).orEmpty()
        }
    }

    private fun preferences() = getSharedPreferences(ProviderConfig.PREFS_NAME, MODE_PRIVATE)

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
}
