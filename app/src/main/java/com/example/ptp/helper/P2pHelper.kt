package com.example.ptp.helper

import android.Manifest
import android.content.Context
import android.content.Context.WIFI_P2P_SERVICE
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.example.ptp.MyApp
import com.example.ptp.composition.Peer
import com.example.ptp.`object`.P2pConnection

class P2pHelper(private val context: Context) {
    val manager: WifiP2pManager? by lazy {
        context.getSystemService(WIFI_P2P_SERVICE) as? WifiP2pManager
    }
    var channel: WifiP2pManager.Channel? = null

    fun init() {
        channel = manager?.initialize(context, context.mainLooper, null)
    }

    fun discoverPeers() {
        if (!hasPermission()) {
            Toast.makeText(context, "没权限", Toast.LENGTH_SHORT).show()
            return
        }
        manager?.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "discoverPeers ok")
            }

            override fun onFailure(reason: Int) {
                Log.d(TAG, "discoverPeers failed: $reason")
            }
        })
    }

    fun connect(peer: Peer) {
        val channel = channel ?: return
        if (!hasPermission()) {
            Toast.makeText(context, "没权限", Toast.LENGTH_SHORT).show()
            return
        }
        val config = WifiP2pConfig().apply { deviceAddress = peer.address }
        doConnect(channel, config, retried = false)
    }

    /**
     * 主动查一次连接状态。
     * 用来覆盖「Activity 重建时 P2P 已经连着、但不会有新广播」的情况。
     */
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
            MyApp.instance.p2pContainer.store.updateConnection(connection)
        }
    }

    private fun doConnect(
        channel: WifiP2pManager.Channel,
        config: WifiP2pConfig,
        retried: Boolean
    ) {
        manager?.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Toast.makeText(context, "正在连接", Toast.LENGTH_SHORT).show()
            }

            override fun onFailure(reason: Int) {
                // BUSY：已经存在组，先删组再重试一次
                if (reason == WifiP2pManager.BUSY && !retried) {
                    Log.d(TAG, "connect busy, removeGroup and retry")
                    manager?.removeGroup(channel, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = doConnect(channel, config, retried = true)
                        override fun onFailure(reason: Int) {
                            Toast.makeText(context, "连接失败($reason)", Toast.LENGTH_SHORT).show()
                        }
                    })
                } else {
                    Toast.makeText(context, "连接失败($reason)", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun hasPermission(): Boolean = ActivityCompat.checkSelfPermission(
        context,
        Manifest.permission.NEARBY_WIFI_DEVICES
    ) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val TAG = "CatCat"
    }
}
