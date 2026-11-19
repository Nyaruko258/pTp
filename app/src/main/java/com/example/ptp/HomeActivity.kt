package com.example.ptp

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.composition.P2pTransfer
import com.example.ptp.composition.PeerAdapter
import com.example.ptp.helper.P2pHelper
import com.example.ptp.helper.PermissionHelper
import com.example.ptp.`object`.P2pReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeActivity : AppCompatActivity(R.layout.activity_home) {
    private val permissionHelper = PermissionHelper(this)
    private val p2pHelper = P2pHelper(this)
    private lateinit var p2pReceiver: P2pReceiver
    private lateinit var transfer: P2pTransfer

    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var inputView: EditText
    private lateinit var progressBar: ProgressBar

    private val peerAdapter = PeerAdapter { peer ->
        permissionHelper.ensureP2pPermission(onGranted = { p2pHelper.connect(peer) })
    }

    // 用系统文件选择器，不需要存储权限
    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { copyToCache(uri) }
            if (file == null) {
                log("读取所选文件失败")
                return@launch
            }
            log("准备发送：${file.name}（${formatSize(file.length())}）")
            val ok = transfer.sendFile(file)
            progressBar.visibility = ProgressBar.INVISIBLE
            if (!ok) log("发送失败：未连接或读取出错")
        }
    }

    @SuppressLint("MissingPermission", "UseCompatLoadingForDrawables")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p2pHelper.init()

        val manager = p2pHelper.manager
        val channel = p2pHelper.channel
        if (manager == null || channel == null) {
            Toast.makeText(this, "本机不支持 Wi-Fi Direct", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        p2pReceiver = P2pReceiver(manager, channel)

        statusView = findViewById(R.id.status)
        logView = findViewById(R.id.log)
        logScroll = findViewById(R.id.logScroll)
        inputView = findViewById(R.id.input)
        progressBar = findViewById(R.id.progress)

        transfer = P2pTransfer(
            saveDir = File(getExternalFilesDir(null), "received"),
            scope = lifecycleScope,
            onLog = { message -> runOnUiThread { log(message) } },
            onText = { text -> runOnUiThread { log("对方: $text") } },
            onFile = { file ->
                runOnUiThread {
                    progressBar.visibility = ProgressBar.INVISIBLE
                    log("文件已保存: ${file.absolutePath}")
                }
            },
            onProgress = { done, total ->
                runOnUiThread {
                    progressBar.visibility = ProgressBar.VISIBLE
                    progressBar.progress = if (total <= 0L) 0 else ((done * 100) / total).toInt()
                }
            }
        )

        findViewById<Button>(R.id.search).setOnClickListener {
            permissionHelper.ensureP2pPermission(onGranted = { p2pHelper.discoverPeers() })
        }
        findViewById<Button>(R.id.sendText).setOnClickListener { sendCurrentText() }
        findViewById<Button>(R.id.pickFile).setOnClickListener { pickFileToSend() }

        val recyclerView = findViewById<RecyclerView>(R.id.PeerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = peerAdapter
        recyclerView.addItemDecoration(
            DividerItemDecoration(this, DividerItemDecoration.VERTICAL).apply {
                setDrawable(ContextCompat.getDrawable(this@HomeActivity, R.drawable.divider_2dp)!!)
            }
        )

        // Activity 重建时可能已经连着但没有新的广播，主动查一次连接状态
        p2pHelper.refreshConnection()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    MyApp.instance.p2pContainer.store.peerFlow.collect { peerAdapter.submitList(it) }
                }
                launch {
                    MyApp.instance.p2pContainer.store.connectionFlow.collect { conn ->
                        if (conn?.groupFormed != true) {
                            statusView.text = "未连接"
                            transfer.close()
                            return@collect
                        }
                        val role = if (conn.isGroupOwner) "组主" else "组员"
                        statusView.text = "已连接（$role）：${conn.groupOwnerAddress}"
                        bindWifiNetworkForTransfer()
                        if (conn.isGroupOwner) {
                            transfer.startServer()
                        } else {
                            conn.groupOwnerAddress?.let { transfer.connect(it) }
                        }
                    }
                }
            }
        }

        log("点「Search」搜索设备，点列表里的设备建立连接")
    }

    private fun sendCurrentText() {
        val text = inputView.text.toString().trim()
        if (text.isEmpty()) return
        if (!transfer.isConnected()) {
            log("还没有连接，先搜索并连接设备")
            return
        }
        lifecycleScope.launch {
            if (transfer.sendText(text)) {
                log("我: $text")
                inputView.setText("")
            } else {
                log("发送失败")
            }
        }
    }

    private fun pickFileToSend() {
        if (!transfer.isConnected()) {
            log("还没有连接，先搜索并连接设备")
            return
        }
        runCatching { pickFile.launch(arrayOf("*/*")) }
            .onFailure { log("打不开文件选择器：${it.message}") }
    }

    /**
     * 模拟器上 App 的默认网络是蜂窝（eth0），走的不是和另一台模拟器共享的 wlan0，
     * 所以这里把进程显式切到 Wi-Fi 网络。真机不切，保持 Wi-Fi Direct 的默认行为。
     */
    private fun bindWifiNetworkForTransfer() {
        if (!isProbablyEmulator()) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val wifi = runCatching {
            cm.allNetworks.firstOrNull { network ->
                cm.getLinkProperties(network)?.interfaceName == "wlan0"
            }
        }.getOrNull() ?: return
        val bound = runCatching { cm.bindProcessToNetwork(wifi) }.getOrDefault(false)
        log(if (bound) "已把进程切到 Wi-Fi(wlan0) 网络" else "切换 Wi-Fi 网络失败")
    }

    private fun isProbablyEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.contains("emulator") ||
                Build.MODEL.contains("sdk_gphone") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.HARDWARE.contains("goldfish")

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logView.append("[$time] $message\n")
        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    /** 把选中的 content:// 复制到缓存目录，拿到一个真实的 File 再发。 */
    private fun copyToCache(uri: Uri): File? = runCatching {
        val name = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "shared_file"
        val dir = File(cacheDir, "outgoing").apply { mkdirs() }
        val target = File(dir, File(name).name)
        contentResolver.openInputStream(uri)!!.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target
    }.getOrNull()

    private fun queryDisplayName(uri: Uri): String? {
        var name: String? = null
        runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) name = cursor.getString(0)
            }
        }
        return name
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    override fun onStart() {
        super.onStart()
        if (::p2pReceiver.isInitialized) {
            registerReceiver(p2pReceiver, p2pReceiver.intentFilter, RECEIVER_EXPORTED)
        }
    }

    override fun onStop() {
        if (::p2pReceiver.isInitialized) {
            unregisterReceiver(p2pReceiver)
        }
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::transfer.isInitialized) transfer.close()
    }
}
