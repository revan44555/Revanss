package com.revanss.app.analysis

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

/** Object holding the preference and Keystore aliases used for BYOK provider settings. */
object ProviderConfig {
    const val PREFS_NAME = "ai_provider"
    const val PREF_MODEL = "model"
    const val PREF_PRESET = "preset"
    const val KEY_API_KEY = "openrouter_api_key"
}

/**
 * Stores user-provided provider API keys in Android Keystore-backed AES/GCM
 * encryption. The raw key never enters SharedPreferences, logs, exports or
 * source control; only IV+ciphertext blobs are kept in private preferences.
 */
class SecureKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        ProviderConfig.PREFS_NAME, Context.MODE_PRIVATE
    )
    private val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    fun contains(key: String): Boolean = prefs.contains(storedKey(key))

    fun saveSecret(key: String, value: String) {
        require(value.isNotEmpty()) { "Secret must not be empty." }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        }
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(storedKey(key), encode(cipher.iv, encrypted)).apply()
    }

    fun readSecret(key: String): String? {
        val stored = prefs.getString(storedKey(key), null) ?: return null
        val (iv, ciphertext) = decode(stored)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, requireKey(), IvParameterSpec(iv))
        }
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    fun deleteSecret(key: String) {
        prefs.edit().remove(storedKey(key)).apply()
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    @Synchronized
    private fun requireKey(): SecretKey =
        keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            ?: error("Secure key has not been generated yet.")

    private fun storedKey(key: String): String = "secret:$key"

    private fun encode(iv: ByteArray, ciphertext: ByteArray): String {
        val combined = iv + ciphertext
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decode(stored: String): Pair<ByteArray, ByteArray> {
        val combined = Base64.decode(stored, Base64.NO_WRAP)
        require(combined.size > IV_SIZE) { "Stored secret blob is invalid." }
        return combined.copyOfRange(0, IV_SIZE) to combined.copyOfRange(IV_SIZE, combined.size)
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "revanss_provider_secret"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
