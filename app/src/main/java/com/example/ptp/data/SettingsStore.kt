package com.example.ptp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用设置 */
data class AppSettings(
    val deviceName: String,
    val autoAccept: Boolean,
    val demoMode: Boolean
)

/**
 * 设置项持久化（SharedPreferences），对外暴露 StateFlow 供 ViewModel 使用。
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("ptp_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val stored = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
        val name = stored ?: "pTp-${(1000..9999).random()}".also {
            prefs.edit().putString(KEY_NAME, it).apply()
        }
        return AppSettings(
            deviceName = name,
            autoAccept = prefs.getBoolean(KEY_AUTO_ACCEPT, true),
            demoMode = prefs.getBoolean(KEY_DEMO, false)
        )
    }

    private val _favorites = MutableStateFlow(
        prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
    )
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    fun toggleFavorite(address: String) {
        val current = _favorites.value.toMutableSet()
        if (!current.add(address)) current.remove(address)
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
        _favorites.value = current
    }

    fun updateDeviceName(name: String) {
        val safe = name.trim().ifBlank { "pTp-device" }
        prefs.edit().putString(KEY_NAME, safe).apply()
        _settings.value = _settings.value.copy(deviceName = safe)
    }

    fun setAutoAccept(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ACCEPT, enabled).apply()
        _settings.value = _settings.value.copy(autoAccept = enabled)
    }

    fun setDemoMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEMO, enabled).apply()
        _settings.value = _settings.value.copy(demoMode = enabled)
    }

    private companion object {
        const val KEY_NAME = "device_name"
        const val KEY_AUTO_ACCEPT = "auto_accept"
        const val KEY_DEMO = "demo_mode"
        const val KEY_FAVORITES = "favorites"
    }
}
