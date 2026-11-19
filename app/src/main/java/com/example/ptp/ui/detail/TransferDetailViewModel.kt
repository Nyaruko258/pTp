package com.example.ptp.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ptp.AppContainer
import com.example.ptp.data.TransferRecord
import com.example.ptp.domain.HashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface VerifyState {
    data object Idle : VerifyState
    data object Running : VerifyState
    data class Done(val message: String, val ok: Boolean) : VerifyState
}

/**
 * 详情页逻辑：展示单条记录，并支持重新计算 SHA-256 校验文件完整性。
 */
class TransferDetailViewModel(
    private val container: AppContainer,
    private val recordId: String
) : ViewModel() {

    val record: StateFlow<TransferRecord?> = container.transferStore.records
        .map { list -> list.firstOrNull { it.id == recordId } }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            container.transferStore.find(recordId)
        )

    private val _verify = MutableStateFlow<VerifyState>(VerifyState.Idle)
    val verify: StateFlow<VerifyState> = _verify.asStateFlow()

    fun verifyFile() {
        val current = record.value ?: return
        if (current.textContent != null) {
            _verify.value = VerifyState.Done("文本消息不需要文件校验", true)
            return
        }
        _verify.value = VerifyState.Running
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val file = File(container.receivedDir(), current.fileName)
                when {
                    !file.exists() -> VerifyState.Done("文件不存在（可能已被清理）：${file.name}", false)
                    current.sha256.isNullOrBlank() -> {
                        val actual = HashUtil.sha256(file) ?: ""
                        VerifyState.Done("记录里没有校验值；当前 SHA-256：$actual", true)
                    }
                    else -> {
                        val ok = HashUtil.matches(file, current.sha256)
                        if (ok) VerifyState.Done("校验通过：文件与发送端一致", true)
                        else VerifyState.Done("校验失败：文件内容与记录不一致", false)
                    }
                }
            }
            _verify.value = result
        }
    }
}
