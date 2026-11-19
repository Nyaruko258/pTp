package com.example.ptp.helper

import android.Manifest
import android.content.Context
import android.content.Context.WIFI_P2P_SERVICE
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ptp.MyApp
import com.example.ptp.composition.Peer
import com.example.ptp.`object`.P2pConnection

/**
 * Wi-Fi Direct 的封装：搜索、连接、查询连接状态。
 * 结果通过回调返回，方便 ViewModel 做加载态。
 */
class P2pHelper(private val context: Context) {

    val manager: WifiP2pManager? by lazy {
        context.getSystemService(WIFI_P2P_SERVICE) as? WifiP2pManager
    }

    var channel: WifiP2pManager.Channel? = null
        private set

    fun init(): Boolean {
        channel = manager?.initialize(context, context.mainLooper, null)
        return channel != null
    }

    fun isSupported(): Boolean = manager != null && channel != null

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.NEARBY_WIFI_DEVICES
    ) == PackageManager.PERMISSION_GRANTED

    fun discover(onResult: (success: Boolean, reason: Int) -> Unit = { _, _ -> }) {
        val channel = channel ?: return onResult(false, -1)
        if (!hasPermission()) return onResult(false, -2)
        manager?.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "discoverPeers ok")
                onResult(true, 0)
            }

            override fun onFailure(reason: Int) {
                Log.d(TAG, "discoverPeers failed: $reason")
                onResult(false, reason)
            }
        }) ?: onResult(false, -1)
    }

    fun connect(peer: Peer, onResult: (success: Boolean, reason: Int) -> Unit = { _, _ -> }) {
        val channel = channel ?: return onResult(false, -1)
        if (!hasPermission()) return onResult(false, -2)
        val config = WifiP2pConfig().apply { deviceAddress = peer.address }
        doConnect(channel, config, retried = false, onResult = onResult)
    }

    /** Activity 重建时补查连接状态 */
    fun refreshConnection() {
        val channel = channel ?: return
        if (!hasPermission()) return
        manager?.requestConnectionInfo(channel) { info ->
            val connection = info?.let {
                P2pConnection(
                    groupFormed = it.groupFormed,
                    isGroupOwner = it.isGroupOwner,
                    groupOwnerAddress = it.groupOwnerAddress?.hostAddress
                )
            }
            MyApp.instance.container.peerStore.updateConnection(connection)
        }
    }

    fun disconnect(onResult: () -> Unit = {}) {
        val channel = channel ?: return
        if (!hasPermission()) return onResult()
        manager?.removeGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = onResult()
            override fun onFailure(reason: Int) = onResult()
        })
    }

    private fun doConnect(
        channel: WifiP2pManager.Channel,
        config: WifiP2pConfig,
        retried: Boolean,
        onResult: (Boolean, Int) -> Unit
    ) {
        manager?.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "connect request accepted")
                onResult(true, 0)
            }

            override fun onFailure(reason: Int) {
                if (reason == WifiP2pManager.BUSY && !retried) {
                    manager?.removeGroup(channel, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = doConnect(channel, config, true, onResult)
                        override fun onFailure(reason: Int) = onResult(false, reason)
                    })
                } else {
                    onResult(false, reason)
                }
            }
        }) ?: onResult(false, -1)
    }

    private companion object {
        const val TAG = "P2pHelper"
    }
}
