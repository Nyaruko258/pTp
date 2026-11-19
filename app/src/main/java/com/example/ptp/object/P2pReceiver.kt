package com.example.ptp.`object`

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.ptp.MyApp
import com.example.ptp.composition.Peer

class P2pReceiver(
    private val manager: WifiP2pManager,
    private val channel: WifiP2pManager.Channel
) : BroadcastReceiver() {

    val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "缺少 NEARBY_WIFI_DEVICES，忽略 ${intent.action}")
            return
        }

        when (intent.action) {
            WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                val enabled = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) ==
                        WifiP2pManager.WIFI_P2P_STATE_ENABLED
                Log.d(TAG, "P2P enabled=$enabled")
            }

            WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                manager.requestPeers(channel) { peers: WifiP2pDeviceList? ->
                    val list = peers?.deviceList.orEmpty()
                        .map { Peer(address = it.deviceAddress, name = it.deviceName) }
                    MyApp.instance.p2pContainer.store.update(list)
                    Log.d(TAG, "peers=${list.size}")
                }
            }

            WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                manager.requestConnectionInfo(channel) { info: WifiP2pInfo? ->
                    val store = MyApp.instance.p2pContainer.store
                    val wasConnected = store.connectionFlow.value?.groupFormed == true
                    val connection = info?.let {
                        P2pConnection(
                            groupFormed = it.groupFormed,
                            isGroupOwner = it.isGroupOwner,
                            groupOwnerAddress = it.groupOwnerAddress?.hostAddress
                        )
                    }
                    store.updateConnection(connection)
                    Log.d(TAG, "connection=$connection")
                    if (connection?.groupFormed == true && !wasConnected) {
                        val role = if (connection.isGroupOwner) "组主" else "组员"
                        Toast.makeText(
                            context,
                            "P2P 已连接（$role）：${connection.groupOwnerAddress}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {}
        }
    }

    private companion object {
        const val TAG = "CatCat"
    }
}
