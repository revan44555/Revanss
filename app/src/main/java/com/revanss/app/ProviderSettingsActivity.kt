package com.revanss.app

import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.OpenRouterTranslationProvider
import com.revanss.app.analysis.ProviderConfig
import com.revanss.app.analysis.SecureKeyStore
import com.revanss.app.analysis.TranslationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * BYOK provider settings: the user pastes their own provider API key, which is
 * encrypted into Android Keystore immediately and never shown again. The model
 * id is kept in private preferences. A test translation calls the provider
 * directly from this device; no backend proxy is involved.
 */
class ProviderSettingsActivity : ComponentActivity() {
    private lateinit var secureKeyStore: SecureKeyStore
    private lateinit var apiKeyField: EditText
    private lateinit var modelField: EditText
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureKeyStore = SecureKeyStore(applicationContext)
        buildScreen()
        refreshStatus()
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
            text = getString(R.string.provider_title)
            textSize = 24f
            setTextColor(getColor(R.color.revanss_primary))
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.provider_description)
            textSize = 14f
        })

        apiKeyField = field(root, R.string.provider_api_key, "")
        apiKeyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        modelField = field(root, R.string.provider_model, "")
        modelField.hint = getString(R.string.provider_model_hint)

        root.addView(Button(this).apply {
            text = getString(R.string.provider_save)
            setOnClickListener { saveSettings() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.provider_test)
            setOnClickListener { testTranslation() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.provider_clear_key)
            setOnClickListener { clearKey() }
        })

        statusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(statusText)
        resultText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(12), 0, dp(12))
            contentDescription = getString(R.string.provider_results)
        }
        root.addView(resultText)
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

    private fun saveSettings() {
        val key = apiKeyField.text.toString().trim()
        val model = modelField.text.toString().trim()
        if (key.isBlank() || model.isBlank()) {
            message(getString(R.string.provider_required_fields))
            return
        }
        secureKeyStore.saveSecret(ProviderConfig.KEY_API_KEY, key)
        preferences().edit().putString(ProviderConfig.PREF_MODEL, model).apply()
        apiKeyField.text.clear()
        message(getString(R.string.provider_saved))
        refreshStatus()
    }

    private fun clearKey() {
        secureKeyStore.deleteSecret(ProviderConfig.KEY_API_KEY)
        message(getString(R.string.provider_key_cleared))
        refreshStatus()
    }

    private fun testTranslation() {
        val key = secureKeyStore.readSecret(ProviderConfig.KEY_API_KEY)
        val model = preferences().getString(ProviderConfig.PREF_MODEL, "").orEmpty()
        if (key.isNullOrBlank() || model.isBlank()) {
            message(getString(R.string.provider_not_configured))
            return
        }
        val provider = OpenRouterTranslationProvider(key, model)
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
                resultText.text = getString(R.string.provider_test_success, result.translatedText)
            }.onFailure { error ->
                resultText.text = getString(R.string.provider_test_failed, error.message ?: "")
            }
        }
    }

    private fun refreshStatus() {
        val configured = secureKeyStore.contains(ProviderConfig.KEY_API_KEY)
        val model = preferences().getString(ProviderConfig.PREF_MODEL, "").orEmpty()
        statusText.text = if (configured) {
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
