package com.example.ptp.`object`

import com.example.ptp.composition.Peer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Singleton
// 维护一个全局设备节点的列表与信息.

enum class PeerMapState {
    Uninitialized,
    Success,

}

class P2pContainer {
    val store : PeerStore = PeerStore()
}

class PeerStore{
    private val _peerFlow = MutableStateFlow<List<Peer>>(emptyList())
    val peerFlow: StateFlow<List<Peer>> = _peerFlow.asStateFlow()

    fun update(peers: Collection<Peer>){
        _peerFlow.value = peers.toList()
    }
}

//var storeState : PeerMapState = PeerMapState.Success
//var store : MutableMap<String, String> = mutableMapOf()
//private var peerList = ArrayList<Peer>()
//
//
//fun push(k: String, v: String)
//{
//    store[k] = v
//}
//
//fun pull(k : String): String?
//{
//    return store[k]
//}
//
//fun allKeys(): List<String>
//{
//    return store.keys.toList()
//}
//
//fun allValues(): List<String>
//{
//    return store.values.toList()
//}
//
//fun map(): Map<String, String>
//{
//    return store.toMap()
//}
//
//fun storePeerList()
//{
//    store.forEach { (deviceAddress, deviceName) ->
//        peerList.add(Peer(deviceAddress,deviceName))
//    }
//}
//
//fun getPeerList(): ArrayList<Peer>
//{
//    return peerList
//}

