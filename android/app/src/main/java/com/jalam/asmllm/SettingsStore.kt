package com.jalam.asmllm

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("asmchat", Context.MODE_PRIVATE)

    var threads: Int
        get() = prefs.getInt(KEY_THREADS, 4).coerceIn(1, 8)
        set(value) {
            prefs.edit().putInt(KEY_THREADS, value.coerceIn(1, 8)).apply()
        }

    var modelId: String
        get() = prefs.getString(KEY_MODEL, Models.qwen06.id) ?: Models.qwen06.id
        set(value) {
            prefs.edit().putString(KEY_MODEL, value).apply()
        }

    var showThink: Boolean
        get() = prefs.getBoolean(KEY_THINK, false)
        set(value) {
            prefs.edit().putBoolean(KEY_THINK, value).apply()
        }

    companion object {
        private const val KEY_THREADS = "threads"
        private const val KEY_MODEL = "model"
        private const val KEY_THINK = "think"
    }
}
