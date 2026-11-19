package com.example.ptp.`object`

import com.example.ptp.composition.Peer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 当前 P2P 组网状态 */
data class P2pConnection(
    val groupFormed: Boolean,
    val isGroupOwner: Boolean,
    val groupOwnerAddress: String?
)

/**
 * 设备列表与连接状态的全局缓存（由 P2pReceiver 写入，UI/控制器读取）。
 */
class PeerStore {

    private val _peerFlow = MutableStateFlow<List<Peer>>(emptyList())
    val peerFlow: StateFlow<List<Peer>> = _peerFlow.asStateFlow()

    private val _connectionFlow = MutableStateFlow<P2pConnection?>(null)
    val connectionFlow: StateFlow<P2pConnection?> = _connectionFlow.asStateFlow()

    fun update(peers: Collection<Peer>) {
        _peerFlow.value = peers.toList()
    }

    fun updateConnection(connection: P2pConnection?) {
        _connectionFlow.value = connection
    }
}
