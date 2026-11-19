package com.example.ptp.`object`

import com.example.ptp.composition.Peer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Singleton
// 维护一个全局设备节点的列表与信息.

class P2pContainer {
    val store : PeerStore = PeerStore()
}

data class P2pConnection(
    val groupFormed: Boolean,
    val isGroupOwner: Boolean,
    val groupOwnerAddress: String?
)

class PeerStore{
    private val _peerFlow = MutableStateFlow<List<Peer>>(emptyList())
    val peerFlow: StateFlow<List<Peer>> = _peerFlow.asStateFlow()

    private val _connectionFlow = MutableStateFlow<P2pConnection?>(null)
    val connectionFlow: StateFlow<P2pConnection?> = _connectionFlow.asStateFlow()

    fun update(peers: Collection<Peer>){
        _peerFlow.value = peers.toList()
    }

    fun updateConnection(connection: P2pConnection?){
        _connectionFlow.value = connection
    }
}
