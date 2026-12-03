package com.example.ptp.ui.transfer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ptp.AppContainer
import com.example.ptp.net.ActiveTransfer
import com.example.ptp.net.ConnectionState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * 传输面板逻辑：发文本 / 发文件 / 进度 / 日志。
 */
class TransferViewModel(private val container: AppContainer) : ViewModel() {

    val connection: StateFlow<ConnectionState> = container.controller.connection
    val active: StateFlow<ActiveTransfer?> = container.controller.active
    val logs: StateFlow<List<String>> = container.controller.logs
    val demoMode: StateFlow<Boolean> = container.controller.demoMode
    val pairCode: StateFlow<String?> = container.controller.pairCode
    val paired: StateFlow<Boolean> = container.controller.paired

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    fun sendText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val ok = container.controller.sendText(text.trim())
            _messages.send(if (ok) "已发送" else "发送失败：未连接")
        }
    }

    fun sendFile(uri: Uri) {
        viewModelScope.launch {
            val ok = container.controller.sendFile(uri)
            if (!ok) _messages.send("文件发送失败")
        }
    }

    fun sendFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            uris.forEach { uri ->
                if (container.controller.sendFile(uri)) ok++
            }
            _messages.send("文件发送完成：成功 $ok / ${uris.size}")
        }
    }

    fun clearLogs() = container.controller.clearLogs()

    fun disconnect() = container.controller.disconnect()

    fun confirmPairing() = container.controller.confirmPairing()

    fun isConnected(): Boolean =
        container.controller.connection.value is ConnectionState.Connected
}
