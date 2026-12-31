package com.revanss.app

import android.app.AlertDialog
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.AIProviderPreset
import com.revanss.app.analysis.OpenRouterTranslationProvider
import com.revanss.app.analysis.ProviderModel
import com.revanss.app.analysis.ProviderModelsClient
import com.revanss.app.analysis.ProjectMetadataDatabase
import com.revanss.app.analysis.ProjectMetadataRepository
import com.revanss.app.analysis.ProviderConfig
import com.revanss.app.analysis.SecureKeyStore
import com.revanss.app.analysis.TranslationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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

    private val projectMetadataRepository by lazy {
        ProjectMetadataRepository(
            ProjectMetadataDatabase.getInstance(applicationContext).projectMetadataDao()
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        secureKeyStore = SecureKeyStore(applicationContext)

        projectNameInput = findViewById(R.id.projectNameInput)
        projectMetadataText = findViewById(R.id.projectMetadataText)
        apiKeyInput = findViewById(R.id.apiKeyInput)
        modelInput = findViewById(R.id.modelInput)
        providerPresetGroup = findViewById(R.id.providerPresetGroup)
        providerStatusText = findViewById(R.id.providerStatusText)
        providerResultText = findViewById(R.id.providerResultText)

        findViewById<Button>(R.id.saveProjectButton).setOnClickListener {
            lifecycleScope.launch {
                projectMetadataRepository.saveProjectName(projectNameInput.text.toString())
                Toast.makeText(this@SettingsActivity, getString(R.string.project_saved), Toast.LENGTH_LONG).show()
                loadProjectMetadata()
            }
        }
        findViewById<Button>(R.id.saveProviderButton).setOnClickListener { saveProviderSettings() }
        findViewById<Button>(R.id.testProviderButton).setOnClickListener { testTranslation() }
        findViewById<Button>(R.id.clearProviderButton).setOnClickListener { clearKey() }
        findViewById<Button>(R.id.fetchModelsButton).setOnClickListener { fetchModels() }

        providerPresetGroup.check(
            if (selectedPreset() == AIProviderPreset.NVIDIA) R.id.radioNvidia else R.id.radioOpenRouter
        )
        providerPresetGroup.setOnCheckedChangeListener { _, checkedId ->
            val preset = if (checkedId == R.id.radioNvidia) AIProviderPreset.NVIDIA else AIProviderPreset.OPENROUTER
            preferences().edit().putString(ProviderConfig.PREF_PRESET, preset.id).apply()
            refreshProviderStatus()
        }

        findViewById<TextView>(R.id.appVersionText).text = getString(
            R.string.settings_version,
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        )
        modelInput.setText(preferences().getString(ProviderConfig.PREF_MODEL, "").orEmpty())
        loadProjectMetadata()
        refreshProviderStatus()
    }

    private fun loadProjectMetadata() {
        lifecycleScope.launch {
            val metadata = projectMetadataRepository.get()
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
        val key = apiKeyInput.text.toString().trim()
        val model = modelInput.text.toString().trim()
        if (key.isBlank() || model.isBlank()) {
            message(getString(R.string.provider_required_fields))
            return
        }
        secureKeyStore.saveSecret(ProviderConfig.KEY_API_KEY, key)
        preferences().edit()
            .putString(ProviderConfig.PREF_MODEL, model)
            .putString(ProviderConfig.PREF_PRESET, selectedPreset().id)
            .apply()
        apiKeyInput.text.clear()
        message(getString(R.string.provider_saved))
        refreshProviderStatus()
    }

    private fun clearKey() {
        secureKeyStore.deleteSecret(ProviderConfig.KEY_API_KEY)
        message(getString(R.string.provider_key_cleared))
        refreshProviderStatus()
    }

    private fun testTranslation() {
        val key = secureKeyStore.readSecret(ProviderConfig.KEY_API_KEY)
        val model = modelInput.text.toString().trim()
        if (key.isNullOrBlank() || model.isBlank()) {
            message(getString(R.string.provider_not_configured))
            return
        }
        val provider = OpenRouterTranslationProvider(key, model, preset = selectedPreset())
        lifecycleScope.launch {
            runCatchingCancellable {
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

    private fun selectedPreset(): AIProviderPreset = AIProviderPreset.fromId(
        preferences().getString(ProviderConfig.PREF_PRESET, AIProviderPreset.OPENROUTER.id)
    )

    private fun fetchModels() {
        val preset = selectedPreset()
        val key = secureKeyStore.readSecret(ProviderConfig.KEY_API_KEY).orEmpty()
        providerResultText.text = getString(R.string.settings_models_loading)
        lifecycleScope.launch {
            runCatchingCancellable { ProviderModelsClient(preset, key).listModels() }
                .onSuccess { models ->
                    if (models.isEmpty()) {
                        providerResultText.text = getString(R.string.settings_models_empty)
                    } else {
                        showModelPicker(models)
                    }
                }
                .onFailure { error ->
                    providerResultText.text = getString(R.string.provider_models_failed, error.message ?: "")
                }
        }
    }

    private fun showModelPicker(models: List<ProviderModel>) {
        val labels = models.map { model ->
            (if (model.isFree) "FREE · " else "") + model.name + " (" + model.id + ")"
        }.toTypedArray()
        val current = modelInput.text.toString().trim()
        val selected = models.indexOfFirst { it.id == current }.let { if (it < 0) 0 else it }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_models_title)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                modelInput.setText(models[which].id)
                providerResultText.text = getString(R.string.settings_model_selected, models[which].id)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshProviderStatus() {
        val configured = secureKeyStore.contains(ProviderConfig.KEY_API_KEY)
        val model = preferences().getString(ProviderConfig.PREF_MODEL, "").orEmpty()
        providerStatusText.text = if (configured) {
            getString(R.string.provider_status_configured, model.ifBlank { "?" })
        } else {
            getString(R.string.provider_status_empty)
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
