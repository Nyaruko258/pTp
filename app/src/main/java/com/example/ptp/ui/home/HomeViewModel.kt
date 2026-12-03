package com.example.ptp.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ptp.AppContainer
import com.example.ptp.composition.Peer
import com.example.ptp.data.AppSettings
import com.example.ptp.domain.PeerRanker
import com.example.ptp.domain.RankedPeer
import com.example.ptp.net.ConnectionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * 首页逻辑：设备列表 + 推荐排序 + 连接状态 + 演示模式。
 */
class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val ranked: StateFlow<List<RankedPeer>> = combine(
        container.peerStore.peerFlow,
        container.transferStore.records,
        container.settingsStore.favorites
    ) { peers, records, favorites ->
        PeerRanker.rank(peers, records, favorites)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val connection: StateFlow<ConnectionState> = container.controller.connection
    val settings: StateFlow<AppSettings> = container.settingsStore.settings
    val demoMode: StateFlow<Boolean> = container.controller.demoMode
    val pairCode: StateFlow<String?> = container.controller.pairCode
    val paired: StateFlow<Boolean> = container.controller.paired

    fun scan() = container.controller.discover()

    fun connect(peer: Peer) = container.controller.connect(peer)

    fun toggleFavorite(peer: Peer) = container.settingsStore.toggleFavorite(peer.address)

    fun disconnect() = container.controller.disconnect()

    fun startDemo() = container.controller.startDemo()

    fun confirmPairing() = container.controller.confirmPairing()

    fun refreshPermissionIndependentState() {
        container.p2pHelper.refreshConnection()
    }

    fun hasPermission(): Boolean = container.p2pHelper.hasPermission()

    fun isSupported(): Boolean = container.p2pHelper.isSupported()
}
