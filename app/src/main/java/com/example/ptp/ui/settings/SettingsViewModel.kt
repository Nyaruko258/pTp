package com.example.ptp.ui.settings

import androidx.lifecycle.ViewModel
import com.example.ptp.AppContainer
import com.example.ptp.data.AppSettings
import kotlinx.coroutines.flow.StateFlow

/**
 * 设置页逻辑：设备名、自动接收、演示模式、清空历史。
 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsStore.settings

    val receivedDirPath: String = container.receivedDir().absolutePath

    fun saveDeviceName(name: String) = container.settingsStore.updateDeviceName(name)

    fun setAutoAccept(enabled: Boolean) = container.settingsStore.setAutoAccept(enabled)

    fun setDemoMode(enabled: Boolean) {
        container.settingsStore.setDemoMode(enabled)
        if (enabled) container.controller.startDemo() else container.controller.stopDemo()
    }

    fun clearHistory() = container.transferStore.clear()
}
