package com.snowgemm.openmini.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive settings (Gemini API key) using Android Keystore AES-256-GCM.
 */
class SecureKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("openmini_secure_prefs", Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun saveApiKey(apiKey: String) = saveApiKey("gemini", apiKey)

    fun saveApiKey(providerId: String, apiKey: String) {
        val suffix = safeProviderId(providerId)
        val ctKey = if (suffix == "gemini") PREF_API_KEY_CT else "api_key_" + suffix + "_ct"
        val ivKey = if (suffix == "gemini") PREF_API_KEY_IV else "api_key_" + suffix + "_iv"
        if (apiKey.isBlank()) {
            prefs.edit().remove(ctKey).remove(ivKey).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(apiKey.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(ctKey, Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString(ivKey, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    fun loadApiKey(): String = loadApiKey("gemini")

    fun loadApiKey(providerId: String): String {
        val suffix = safeProviderId(providerId)
        val ctKey = if (suffix == "gemini") PREF_API_KEY_CT else "api_key_" + suffix + "_ct"
        val ivKey = if (suffix == "gemini") PREF_API_KEY_IV else "api_key_" + suffix + "_iv"
        val ctB64 = prefs.getString(ctKey, null) ?: return ""
        val ivB64 = prefs.getString(ivKey, null) ?: return ""
        return runCatching {
            val ct = Base64.decode(ctB64, Base64.NO_WRAP)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun safeProviderId(providerId: String): String =
        providerId.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
            .take(48).ifBlank { "custom" }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "openmini_api_key_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREF_API_KEY_CT = "api_key_ct"
        private const val PREF_API_KEY_IV = "api_key_iv"
    }
}
