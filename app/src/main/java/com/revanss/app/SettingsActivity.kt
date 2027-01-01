package com.revanss.app

import android.content.Intent
import com.revanss.app.log.LogActivity
import com.revanss.app.log.AppLog
import com.revanss.app.analysis.Diagnostics
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.View
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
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

/** Settings screen: BYOK provider configuration and diagnostics. Project folder lives on the main screen. */
class SettingsActivity : FragmentActivity() {
    private lateinit var secureKeyStore: SecureKeyStore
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
    private var loadedApiKey: String? = null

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
        Diagnostics.debug("ui", "Ayarlar ekranı açıldı")
        secureKeyStore = SecureKeyStore(applicationContext)
        ProviderConfig.migrateLegacyModel(preferences())

        apiKeyInput = findViewById(R.id.apiKeyInput)
        modelInput = findViewById(R.id.modelInput)
        providerPresetGroup = findViewById(R.id.providerPresetGroup)
        providerStatusText = findViewById(R.id.providerStatusText)
        providerResultText = findViewById(R.id.providerResultText)
        val providerStatusWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshProviderStatus()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        apiKeyInput.addTextChangedListener(providerStatusWatcher)
        modelInput.addTextChangedListener(providerStatusWatcher)
        supportFragmentManager.setFragmentResultListener(
            ModelPickerDialogFragment.REQUEST_KEY,
            this
        ) { _, bundle ->
            val modelId = bundle.getString(ModelPickerDialogFragment.RESULT_ID).orEmpty()
            if (modelId.isNotBlank()) {
                modelInput.setText(modelId)
                providerResultText.text = getString(R.string.settings_model_selected, modelId)
            }
        }

        findViewById<Button>(R.id.saveProviderButton).setOnClickListener { saveProviderSettings() }
        findViewById<Button>(R.id.testProviderButton).setOnClickListener { testTranslation() }
        findViewById<Button>(R.id.clearProviderButton).setOnClickListener { clearKey() }
        findViewById<Button>(R.id.copyDiagnosticsButton).setOnClickListener { copyDiagnostics() }
        findViewById<Button>(R.id.openLogButton).setOnClickListener {
            Diagnostics.debug("ui", "Günlük ekranı açıldı")
            startActivity(Intent(this, LogActivity::class.java))
        }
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
            Diagnostics.info("settings", "Sağlayıcı değiştirildi: ${preset.displayName}")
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
        refreshProviderStatus()
    }

    private fun saveProviderSettings() {
        val preset = selectedPreset()
        val key = ProviderConfig.cleanApiKey(apiKeyInput.text.toString())
        val model = modelInput.text.toString().trim()
        Diagnostics.info("settings", "Kaydet düğmesi: ${preset.displayName}", "model ${model.ifBlank { "-" }} · anahtar ${if (key.isBlank()) "boş" else "girilmiş"}")
        if (key.isBlank() || model.isBlank()) {
            Diagnostics.warn("settings", "Kayıt reddedildi: anahtar veya model boş")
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
                Diagnostics.info("settings", "Sağlayıcı ayarları kaydedildi", "${preset.displayName} · model $model · anahtar güvenli depoda")
                if (selectedPreset() == preset) {
                    loadedApiKey = key
                    apiKeyInput.setText(key)
                    modelInput.setText(model)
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
        loadedApiKey = null
        apiKeyInput.text.clear()
        Diagnostics.info("settings", "API anahtarı silindi: ${preset.displayName}")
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
            append("\nRecent log (newest last):\n")
            append(AppLog.exportText(40).ifBlank { "-" }).append('\n')
        }
    }

    private fun copyDiagnostics() {
        lifecycleScope.launch {
            runCatchingCancellable { collectDiagnostics() }
                .onSuccess { text ->
                    val clipboard = getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("revanss-diagnostics", text))
                    Diagnostics.debug("ui", "Tanılama panoya kopyalandı")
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
        val enteredKey = ProviderConfig.cleanApiKey(apiKeyInput.text.toString())
        val model = modelInput.text.toString().trim().ifBlank {
            ProviderConfig.readModel(preferences(), preset)
        }
        Diagnostics.info(
            "settings",
            "Çeviri testi başlatıldı: ${preset.displayName}",
            "model ${model.ifBlank { "-" }} · anahtar ${if (enteredKey.isNotBlank()) "ekrandan (kaydedilmemiş olabilir)" else "kayıtlı depodan"}"
        )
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
                // The test runs in the background; never show its result under a different provider.
                Diagnostics.info("settings", "Çeviri testi başarılı: ${preset.displayName}")
                if (selectedPreset() == preset) {
                    providerResultText.text = getString(R.string.provider_test_success, result.translatedText)
                    providerResultText.setTextColor(getColor(R.color.revanss_success))
                }
            }.onFailure { error ->
                Diagnostics.error("settings", "Çeviri testi başarısız: ${preset.displayName}", error.message)
                if (selectedPreset() == preset) {
                    providerResultText.text = getString(R.string.provider_test_failed, error.message ?: "")
                    providerResultText.setTextColor(getColor(R.color.revanss_error))
                }
            }
        }
    }

    private fun toggleAdvanced() {
        advancedVisible = !advancedVisible
        Diagnostics.debug("ui", if (advancedVisible) "Gelişmiş ayarlar açıldı" else "Gelişmiş ayarlar kapatıldı")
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
        val enteredKey = ProviderConfig.cleanApiKey(apiKeyInput.text.toString())
        Diagnostics.debug("ui", "Modeller düğmesine basıldı: ${preset.displayName}")
        providerResultText.text = getString(R.string.settings_models_loading)
        lifecycleScope.launch {
            runCatchingCancellable {
                val key = resolveApiKey(enteredKey, preset)
                ProviderModelsClient(preset, key).listModels()
            }.onSuccess { models ->
                if (models.isEmpty()) {
                    providerResultText.text = getString(R.string.settings_models_empty)
                } else {
                    providerResultText.text = getString(R.string.settings_models_loaded, models.size)
                    showModelPicker(models)
                }
            }.onFailure { error ->
                providerResultText.text = getString(R.string.provider_models_failed, error.message ?: "")
            }
        }
    }

    private fun showModelPicker(models: List<ProviderModel>) {
        if (supportFragmentManager.findFragmentByTag(ModelPickerDialogFragment.TAG) != null) return
        ModelPickerDialogFragment.newInstance(models, modelInput.text.toString().trim())
            .show(supportFragmentManager, ModelPickerDialogFragment.TAG)
    }

    private fun refreshProviderStatus() {
        val preset = selectedPreset()
        val configured = !loadedApiKey.isNullOrBlank() || runCatching {
            secureKeyStore.contains(ProviderConfig.apiKeyStorageKey(preset))
        }.getOrDefault(false)
        val savedModel = ProviderConfig.readModel(preferences(), preset)
        val keyChanged = ProviderConfig.cleanApiKey(apiKeyInput.text.toString()) != loadedApiKey.orEmpty()
        val modelChanged = modelInput.text.toString().trim() != savedModel
        // Colour carries the state: amber = unsaved, green = ready, grey = nothing saved yet.
        val (text, color) = when {
            keyChanged || modelChanged -> getString(R.string.provider_status_unsaved) to R.color.revanss_accent
            configured -> getString(R.string.provider_status_configured, savedModel.ifBlank { "?" }) to R.color.revanss_success
            else -> getString(R.string.provider_status_empty) to R.color.revanss_text_secondary
        }
        providerStatusText.text = text
        providerStatusText.setTextColor(getColor(color))
    }

    private fun loadStoredApiKey() {
        val preset = selectedPreset()
        val generation = ++providerLoadGeneration
        loadedApiKey = null
        apiKeyInput.text.clear()
        lifecycleScope.launch {
            val stored = withContext(Dispatchers.IO) {
                runCatching {
                    secureKeyStore.readSecret(ProviderConfig.apiKeyStorageKey(preset))
                }.getOrNull()
            }
            if (generation == providerLoadGeneration && selectedPreset() == preset) {
                loadedApiKey = stored
                if (!stored.isNullOrBlank()) {
                    apiKeyInput.setText(stored)
                }
                refreshProviderStatus()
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
