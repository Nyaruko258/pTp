package com.example.ptp

import android.content.Context
import com.example.ptp.data.SettingsStore
import com.example.ptp.data.TransferStore
import com.example.ptp.helper.P2pHelper
import com.example.ptp.`object`.PeerStore
import com.example.ptp.net.TransferController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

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

    val peerStore = PeerStore()

    val p2pHelper = P2pHelper(appContext)

    val controller = TransferController(appContext, this)

    init {
        p2pHelper.init()
        transferStore.load()
        controller.start()
    }

    /** 接收文件保存目录 */
    fun receivedDir(): File = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "received")
}
