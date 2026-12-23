package com.nexora.quickai.config

import android.content.Context

class NexoraConfig(context: Context) {
    companion object {
        const val DEFAULT_MODEL = "qwen3:0.6b"
    }
    val prefs = context.applicationContext.getSharedPreferences("nexora_v5", Context.MODE_PRIVATE)
    val model: String get() = prefs.getString("local_model", DEFAULT_MODEL)
        ?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
    // New opt-in: do not automatically enable changed memory behavior on upgrade.
    val memoryEnabled: Boolean get() = prefs.getBoolean("local_memory_enabled", false)

    init {
        // The local edition no longer reads or uses NVIDIA credentials.
        if (prefs.contains("encrypted_api_key") || prefs.contains("api_key") || prefs.contains("selected_model")) {
            prefs.edit().remove("encrypted_api_key").remove("api_key").remove("selected_model").apply()
        }
    }

    fun save(model: String, memoryEnabled: Boolean) {
        prefs.edit().putString("local_model", model.trim())
            .putBoolean("local_memory_enabled", memoryEnabled)
            .apply()
    }
}
