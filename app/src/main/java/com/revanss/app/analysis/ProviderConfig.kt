package com.revanss.app.analysis

import android.content.SharedPreferences

object ProviderConfig {

    /**
     * Keeps only printable ASCII without spaces. Keys copied from a browser or chat often carry
     * spaces, line breaks or zero-width characters; those end up inside the Authorization header
     * and the provider then rejects the request as if no key were sent.
     */
    fun cleanApiKey(raw: String): String = buildString {
        for (ch in raw) if (ch.code in 0x21..0x7E) append(ch)
    }
    const val PREFS_NAME = "ai_provider"
    const val PREF_MODEL = "model"
    const val PREF_PRESET = "preset"
    const val KEY_API_KEY = "openrouter_api_key"
    const val KEY_API_KEY_NVIDIA = "nvidia_api_key"

    fun apiKeyStorageKey(preset: AIProviderPreset): String = when (preset) {
        AIProviderPreset.OPENROUTER -> KEY_API_KEY
        AIProviderPreset.NVIDIA -> KEY_API_KEY_NVIDIA
    }

    fun modelStorageKey(preset: AIProviderPreset): String = "model:${preset.id}"

    fun readModel(preferences: SharedPreferences, preset: AIProviderPreset): String {
        val specific = preferences.getString(modelStorageKey(preset), null)
        if (specific != null) return specific
        if (preset == AIProviderPreset.NVIDIA) return ""
        val currentPreset = preferences.getString(PREF_PRESET, AIProviderPreset.OPENROUTER.id)
        if (currentPreset != preset.id) return ""
        return preferences.getString(PREF_MODEL, "").orEmpty()
    }

    fun writeModel(preferences: SharedPreferences, preset: AIProviderPreset, model: String) {
        preferences.edit().putString(modelStorageKey(preset), model).apply()
    }

    fun migrateLegacyModel(preferences: SharedPreferences) {
        if (!preferences.contains(PREF_MODEL)) return
        val preset = AIProviderPreset.fromId(preferences.getString(PREF_PRESET, AIProviderPreset.OPENROUTER.id))
        if (preset != AIProviderPreset.OPENROUTER) return
        val editor = preferences.edit()
        if (preferences.getString(modelStorageKey(preset), null) == null) {
            editor.putString(modelStorageKey(preset), preferences.getString(PREF_MODEL, "").orEmpty())
        }
        editor.remove(PREF_MODEL).apply()
    }
}
