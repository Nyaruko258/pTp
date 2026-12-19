package com.example.ptp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.example.ptp.data.SettingsStore
import com.example.ptp.data.TransferStore
import com.example.ptp.helper.P2pHelper
import com.example.ptp.`object`.PeerStore
import com.example.ptp.net.TransferController
import com.example.ptp.social.data.ChatStore
import com.example.ptp.social.net.ChatController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 应用级依赖容器：所有需要的单例都在这里创建，ViewModel 通过 MyApp.container 取用。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsStore = SettingsStore(appContext)

    val transferStore = TransferStore(
        file = File(appContext.filesDir, "transfers.json"),
        scope = appScope
    )

    val chatStore = ChatStore(File(appContext.filesDir, "chat_messages.json"), appScope)

    val peerStore = PeerStore()

    val p2pHelper = P2pHelper(appContext)

    val controller = TransferController(appContext, this)

    val chatController = ChatController(this)

    init {
        p2pHelper.init()
        transferStore.load()
        chatStore.load()
        controller.start()
        chatController.start()
    }

    /** 接收文件保存目录 */
    fun receivedDir(): File = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "received")

    /** 语音消息保存目录 */
    fun voiceDir(): File = File(receivedDir(), "chat_voice")

    /** 虚拟/真实 Wi-Fi 网卡（wlan0）对应的 Network，用于聊天 socket 绑定，避免走 eth0 NAT */
    fun wlanNetwork(): Network? {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        return cm.allNetworks.firstOrNull { n ->
            cm.getLinkProperties(n)?.interfaceName == "wlan0"
        }
    }

    /** wlan0 的 IPv4 地址（无则返回 null） */
    fun wlanIp(): String? {
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .forEach { nif ->
                    if (nif.name == "wlan0" && nif.isUp) {
                        nif.inetAddresses.asSequence()
                            .filterIsInstance<Inet4Address>()
                            .forEach { return it.hostAddress }
                    }
                }
        }
        return null
    }

    /** 把进程默认网络绑定到 wlan0（模拟器多网卡时，app 默认走 eth0 NAT，需强制走虚拟 Wi-Fi） */
    fun bindProcessToWlan() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        wlanNetwork()?.let { runCatching { cm.bindProcessToNetwork(it) } }
    }
}
