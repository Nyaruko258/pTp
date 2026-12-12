package com.example.ptp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** 应用设置 */
data class AppSettings(
    /** 稳定设备标识（首次生成后持久化，用于聊天身份，不随改名变化） */
    val deviceId: String,
    val deviceName: String,
    val autoAccept: Boolean
)

/**
 * 设置项持久化（SharedPreferences），对外暴露 StateFlow 供 ViewModel 使用。
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("ptp_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val deviceId = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(KEY_DEVICE_ID, it).apply()
            }
        val stored = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
        val name = stored ?: "pTp-${(1000..9999).random()}".also {
            prefs.edit().putString(KEY_NAME, it).apply()
        }
        return AppSettings(
            deviceId = deviceId,
            deviceName = name,
            autoAccept = prefs.getBoolean(KEY_AUTO_ACCEPT, true)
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

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_NAME = "device_name"
        const val KEY_AUTO_ACCEPT = "auto_accept"
        const val KEY_FAVORITES = "favorites"
    }
}
