package com.example.ptp.net

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.ptp.AppContainer
import com.example.ptp.composition.P2pTransfer
import com.example.ptp.composition.Peer
import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import com.example.ptp.domain.TransferPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 连接状态 */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Scanning : ConnectionState
    data class Connecting(val peerName: String) : ConnectionState
    data class Connected(
        val isGroupOwner: Boolean,
        val address: String,
        val peerName: String
    ) : ConnectionState

    data class Failed(val message: String) : ConnectionState
}

/** 正在进行的传输 */
data class ActiveTransfer(
    val name: String,
    val transferred: Long,
    val total: Long,
    val receiving: Boolean,
    val startedAt: Long = System.currentTimeMillis()
) {
    val percent: Int
        get() = if (total <= 0L) 0 else ((transferred * 100) / total).toInt().coerceIn(0, 100)

    /** 实时速度（字节/秒） */
    val speedBytesPerSecond: Long
        get() = TransferPlanner.speedBytesPerSecond(transferred, elapsedMs)

    /** 剩余时间（毫秒），未知返回 -1 */
    val etaMillis: Long
        get() = TransferPlanner.etaMillis(transferred, total, elapsedMs)

    private val elapsedMs: Long
        get() = System.currentTimeMillis() - startedAt
}

/**
 * 传输中枢（应用级单例）：
 * - 监听 P2P 组网状态，组主监听端口、组员连接组主
 * - 承载 发送/接收，写传输历史
 * - 传输期间拉起前台服务
 */
class TransferController(
    private val context: Context,
    private val container: AppContainer
) {

    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private val _active = MutableStateFlow<ActiveTransfer?>(null)
    val active: StateFlow<ActiveTransfer?> = _active.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _pairCode = MutableStateFlow<String?>(null)
    val pairCode: StateFlow<String?> = _pairCode.asStateFlow()

    private val _paired = MutableStateFlow(false)
    val paired: StateFlow<Boolean> = _paired.asStateFlow()

    private val _demoMode = MutableStateFlow(false)
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private var transfer: P2pTransfer? = null
    private var demoServer: P2pTransfer? = null
    private var connectedPeer: Peer? = null
    private var serviceRunning = false

    fun start() {
        container.appScope.launch {
            container.peerStore.connectionFlow.collect { connection -> onConnectionChanged(connection) }
        }
    }

    // ---------------------------------------------------------------- 连接

    fun discover(onResult: (Boolean) -> Unit = {}) {
        if (!container.p2pHelper.hasPermission()) {
            log("没有附近设备权限，无法搜索")
            _connection.value = ConnectionState.Failed("缺少附近设备权限")
            onResult(false)
            return
        }
        _connection.value = ConnectionState.Scanning
        container.p2pHelper.discover { ok, reason ->
            if (!ok) {
                _connection.value = ConnectionState.Failed("搜索失败（原因码 $reason）")
                log("搜索失败（原因码 $reason）")
            } else {
                _connection.value = ConnectionState.Idle
            }
            onResult(ok)
        }
    }

    fun connect(peer: Peer) {
        if (!container.p2pHelper.hasPermission()) {
            _connection.value = ConnectionState.Failed("缺少附近设备权限")
            log("缺少附近设备权限，无法连接")
            return
        }
        _connection.value = ConnectionState.Connecting(peer.name.ifBlank { peer.address })
        connectedPeer = peer
        log("正在连接 ${peer.name.ifBlank { peer.address }}…")
        container.p2pHelper.connect(peer) { ok, reason ->
            if (!ok) {
                _connection.value = ConnectionState.Failed("连接失败（原因码 $reason）")
                log("连接失败（原因码 $reason）")
            }
        }
    }

    fun disconnect() {
        container.p2pHelper.disconnect()
        container.chatController.disconnect()
        stopDemo()
        cleanupConnection()
        container.peerStore.updateConnection(null)
        _connection.value = ConnectionState.Idle
    }

    /** 用户核对配对码后确认，双方都确认后启用加密 */
    fun confirmPairing() {
        transfer?.confirmPairing()
        demoServer?.confirmPairing()
    }

    /** 单机演示模式：本机回环，一个进程同时扮演发送端与接收端，用于无第二台设备时演示收发全流程 */
    fun startDemo() {
        stopDemo()
        _demoMode.value = true
        connectedPeer = Peer("127.0.0.1", "演示对端")
        _connection.value = ConnectionState.Connected(isGroupOwner = false, address = "127.0.0.1", peerName = "演示对端")
        log("演示模式：本机回环，模拟发送端与接收端")

        val dir = container.receivedDir().apply { mkdirs() }
        demoServer = P2pTransfer(
            scope = container.appScope,
            saveDir = dir,
            onLog = { m -> log("接收端：$m") },
            onText = ::onTextReceived,
            onFileReceived = { f, s, r -> onFileReceived(f, s, r) },
            onReceiveProgress = { n, s, t -> updateActive(n, s, t, receiving = true) },
            shouldAccept = { _, _ -> true },
            onPairCode = { code -> _pairCode.value = code },
            onPaired = { log("接收端传输已加密") }
        ).also { it.startServer() }

        val client = ensureTransfer()
        // 等服务端监听就绪后再连本机，避免时序竞态
        container.appScope.launch {
            kotlinx.coroutines.delay(500)
            client.connect("127.0.0.1")
        }
    }

    fun stopDemo() {
        demoServer?.close()
        demoServer = null
        _demoMode.value = false
    }

    /** 演示模式：生成并发送一个示例文件，走真实发送链路（回环接收后落盘） */
    suspend fun sendDemoFile(): Boolean = withContext(Dispatchers.IO) {
        val t = transfer ?: return@withContext false
        if (!t.isConnected()) {
            log("还没有连接，无法发送示例文件")
            return@withContext false
        }
        val file = generateDemoFile()
        val record = newRecord(file.name, file.length(), Direction.SEND)
        container.transferStore.upsert(record)
        log("开始发送 ${file.name}（${TransferPlanner.humanSize(file.length())}）")
        val outcome = t.sendFile(file)
        finishRecord(
            record.id, outcome.ok, file.length(), null,
            if (outcome.ok) null else "文件发送失败", outcome.resumedBytes
        )
        _active.value = null
        outcome.ok
    }

    private fun onConnectionChanged(connection: com.example.ptp.`object`.P2pConnection?) {
        if (connection?.groupFormed != true) {
            if (_connection.value is ConnectionState.Connected) {
                log("组网已断开")
            }
            _connection.value = ConnectionState.Idle
            cleanupConnection()
            return
        }

        val address = connection.groupOwnerAddress ?: return
        val peerName = connectedPeer?.name?.ifBlank { connectedPeer?.address } ?: address
        _connection.value = ConnectionState.Connected(
            isGroupOwner = connection.isGroupOwner,
            address = address,
            peerName = peerName
        )
        log(if (connection.isGroupOwner) "组主：等待对方连接…" else "组员：连接组主 $address…")

        bindWifiIfEmulator()
        val t = ensureTransfer()
        if (connection.isGroupOwner) t.startServer() else t.connect(address)
        startService()
    }

    // ---------------------------------------------------------------- 发送

    suspend fun sendText(text: String): Boolean {
        val t = transfer ?: return false
        if (!t.isConnected()) {
            log("还没有连接到对端")
            return false
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        val record = newRecord(
            fileName = "文本消息",
            size = bytes.size.toLong(),
            direction = Direction.SEND,
            textContent = text
        )
        container.transferStore.upsert(record)
        val ok = t.sendText(text)
        finishRecord(record.id, ok, bytes.size.toLong(), null, if (ok) null else "文本发送失败")
        log(if (ok) "已发送文本" else "文本发送失败")
        return ok
    }

    suspend fun sendFile(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val t = transfer ?: return@withContext false
        if (!t.isConnected()) {
            log("还没有连接到对端")
            return@withContext false
        }
        val file = copyToCache(uri) ?: run {
            log("读取所选文件失败")
            return@withContext false
        }
        val record = newRecord(file.name, file.length(), Direction.SEND)
        container.transferStore.upsert(record)
        log("开始发送 ${file.name}（${TransferPlanner.humanSize(file.length())}）")
        val outcome = t.sendFile(file)
        finishRecord(
            record.id, outcome.ok, file.length(), null,
            if (outcome.ok) null else "文件发送失败", outcome.resumedBytes
        )
        _active.value = null
        outcome.ok
    }

    // ---------------------------------------------------------------- 接收

    private fun onTextReceived(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val record = newRecord("文本消息", bytes.size.toLong(), Direction.RECEIVE, textContent = text)
        container.transferStore.upsert(record.copy(status = Status.SUCCESS, transmittedBytes = bytes.size.toLong(), finishedAt = System.currentTimeMillis()))
        log("对方：$text")
    }

    private fun onFileReceived(file: File, sha256: String?, resumedBytes: Long) {
        val record = newRecord(file.name, file.length(), Direction.RECEIVE).copy(
            status = Status.SUCCESS,
            transmittedBytes = file.length(),
            finishedAt = System.currentTimeMillis(),
            sha256 = sha256,
            resumedBytes = resumedBytes
        )
        container.transferStore.upsert(record)
        _active.value = null
        log("已保存 ${file.name} → ${file.absolutePath}")
    }

    // ---------------------------------------------------------------- 内部

    private fun ensureTransfer(): P2pTransfer {
        transfer?.let { return it }
        val dir = container.receivedDir().apply { mkdirs() }
        val created = P2pTransfer(
            scope = container.appScope,
            saveDir = dir,
            onLog = ::log,
            onText = ::onTextReceived,
            onFileReceived = { file, sha, resumed -> onFileReceived(file, sha, resumed) },
            onSendProgress = { name, sent, total ->
                updateActive(name, sent, total, receiving = false)
            },
            onReceiveProgress = { name, sent, total ->
                updateActive(name, sent, total, receiving = true)
            },
            shouldAccept = { _, _ -> container.settingsStore.settings.value.autoAccept },
            onPairCode = { code -> _pairCode.value = code },
            onPaired = {
                _paired.value = true
                _pairCode.value = null
                log("配对完成，传输已加密")
            }
        )
        transfer = created
        return created
    }

    private fun newRecord(
        fileName: String,
        size: Long,
        direction: Direction,
        textContent: String? = null
    ): TransferRecord = TransferRecord(
        id = UUID.randomUUID().toString(),
        peerName = connectedPeer?.name?.ifBlank { connectedPeer?.address } ?: "未知设备",
        peerAddress = connectedPeer?.address.orEmpty(),
        fileName = fileName,
        sizeBytes = size,
        transmittedBytes = 0,
        direction = direction,
        status = Status.RUNNING,
        startedAt = System.currentTimeMillis(),
        textContent = textContent
    )

    private fun finishRecord(
        id: String,
        ok: Boolean,
        bytes: Long,
        sha256: String?,
        error: String?,
        resumedBytes: Long = 0
    ) {
        container.transferStore.update(id) {
            it.copy(
                status = if (ok) Status.SUCCESS else Status.FAILED,
                transmittedBytes = if (ok) bytes else it.transmittedBytes,
                finishedAt = System.currentTimeMillis(),
                sha256 = sha256,
                error = error,
                resumedBytes = resumedBytes
            )
        }
    }

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "[$time] $message"
        _logs.value = (_logs.value + line).takeLast(MAX_LOGS)
    }

    /** 更新进行中的传输状态；同一次传输（同名同方向）复用开始时间，保证速度/ETA 计算正确 */
    private fun updateActive(name: String, transferred: Long, total: Long, receiving: Boolean) {
        val current = _active.value
        val startedAt = if (current != null && current.name == name && current.receiving == receiving) {
            current.startedAt
        } else {
            System.currentTimeMillis()
        }
        _active.value = ActiveTransfer(name, transferred, total, receiving, startedAt)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    /** 生成一个固定内容的示例文件，用于演示模式下的文件发送 */
    private fun generateDemoFile(): File {
        val dir = File(context.cacheDir, "demo").apply { mkdirs() }
        val file = File(dir, "演示文件.bin")
        if (file.exists() && file.length() > 0) return file
        file.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            val rnd = java.util.Random(20261219)
            repeat(32) {
                rnd.nextBytes(buf)
                out.write(buf)
            }
        }
        return file
    }

    private fun copyToCache(uri: Uri): File? = runCatching {
        val name = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "shared_file"
        val dir = File(context.cacheDir, "outgoing").apply { mkdirs() }
        val target = File(dir, File(name).name)
        context.contentResolver.openInputStream(uri)!!.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target
    }.getOrNull()

    private fun queryDisplayName(uri: Uri): String? {
        var name: String? = null
        runCatching {
            context.contentResolver.query(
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

    /** 模拟器上 App 默认走蜂窝，切到 Wi-Fi 才能和另一台模拟器互通 */
    private fun bindWifiIfEmulator() {
        if (!isProbablyEmulator()) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val wifi = runCatching {
            cm.allNetworks.firstOrNull { network ->
                cm.getLinkProperties(network)?.interfaceName == "wlan0"
            }
        }.getOrNull() ?: return
        runCatching { cm.bindProcessToNetwork(wifi) }
    }

    private fun isProbablyEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.contains("emulator") ||
                Build.MODEL.contains("sdk_gphone") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.HARDWARE.contains("goldfish")

    private fun cleanupConnection() {
        transfer?.close()
        transfer = null
        connectedPeer = null
        _active.value = null
        _pairCode.value = null
        _paired.value = false
        stopService()
    }

    private fun startService() {
        if (serviceRunning) return
        serviceRunning = true
        runCatching {
            val intent = Intent(context, TransferService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun stopService() {
        if (!serviceRunning) return
        serviceRunning = false
        runCatching { context.stopService(Intent(context, TransferService::class.java)) }
    }

    private companion object {
        const val MAX_LOGS = 200
    }
}
