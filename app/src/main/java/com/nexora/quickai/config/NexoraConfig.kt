package com.nexora.quickai.config

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class NexoraConfig(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences("nexora_v5", Context.MODE_PRIVATE)
    val model: String get() = prefs.getString("selected_model", "").orEmpty()
    val memoryEnabled: Boolean get() = prefs.getBoolean("memory_enabled", false)

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "nexora_api_key_v1"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private fun encrypt(key: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(cipher.doFinal(key.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$iv:$data"
    }

    fun readApiKey(): String {
        val value = prefs.getString("encrypted_api_key", null)
        if (value != null) {
            val parts = value.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        }
        // Migrate old installations without losing the current key.
        val old = prefs.getString("api_key", "").orEmpty()
        if (old.isNotBlank()) {
            prefs.edit().putString("encrypted_api_key", encrypt(old)).remove("api_key").apply()
        }
        return old
    }

    fun save(key: String, model: String, memoryEnabled: Boolean) {
        val encrypted = encrypt(key)
        prefs.edit().putString("encrypted_api_key", encrypted)
            .remove("api_key")
            .putString("selected_model", model)
            .putBoolean("memory_enabled", memoryEnabled)
            .apply()
    }
}
