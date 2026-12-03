package com.example.ptp.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ptp.AppContainer
import com.example.ptp.data.StoreState
import com.example.ptp.data.TransferRecord
import com.example.ptp.domain.TransferStats
import com.example.ptp.domain.computeTransferStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 历史列表逻辑：加载态 / 空态 / 错误态由 [state] + [records] 决定。
 */
class HistoryViewModel(private val container: AppContainer) : ViewModel() {

    val records: StateFlow<List<TransferRecord>> = container.transferStore.records
    val state: StateFlow<StoreState> = container.transferStore.state

    val stats: StateFlow<TransferStats> = container.transferStore.records
        .map { computeTransferStats(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransferStats(0, 0, 0, 0))

    fun refresh() = container.transferStore.refresh()

    fun delete(id: String) = container.transferStore.delete(id)

    fun clear() = container.transferStore.clear()
}
