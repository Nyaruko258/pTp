package com.example.ptp.ui.history

import androidx.lifecycle.ViewModel
import com.example.ptp.AppContainer
import com.example.ptp.data.StoreState
import com.example.ptp.data.TransferRecord
import kotlinx.coroutines.flow.StateFlow

/**
 * 历史列表逻辑：加载态 / 空态 / 错误态由 [state] + [records] 决定。
 */
class HistoryViewModel(private val container: AppContainer) : ViewModel() {

    val records: StateFlow<List<TransferRecord>> = container.transferStore.records
    val state: StateFlow<StoreState> = container.transferStore.state

    fun refresh() = container.transferStore.refresh()

    fun delete(id: String) = container.transferStore.delete(id)

    fun clear() = container.transferStore.clear()
}
