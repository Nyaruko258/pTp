package com.example.ptp.composition

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

/**
 * P2P 组网之后的消息/文件传输（TCP，一条长连接）。
 *
 * 分组主调用 [startServer]，组员调用 [connect]；连接建立后任意一方都可以
 * 调用 [sendText] / [sendFile]，收到的内容通过构造参数里的回调抛出。
 *
 * 帧格式：type(4) + 文件名长度(4) + 文件名(UTF-8) + 数据长度(8) + 数据
 *   type = 1 文本（文件名为空）
 *   type = 2 文件（文件名为原文件名）
 */
class P2pTransfer(
    private val saveDir: File,
    private val scope: CoroutineScope,
    private val port: Int = DEFAULT_PORT,
    private val onLog: (String) -> Unit = {},
    private val onText: (String) -> Unit = {},
    private val onFile: (File) -> Unit = {},
    private val onProgress: (done: Long, total: Long) -> Unit = { _, _ -> }
) {

    private val writeLock = Mutex()
    private var serverJob: Job? = null
    private var connectJob: Job? = null
    private var readJob: Job? = null
    private var server: ServerSocket? = null

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var out: DataOutputStream? = null

    @Volatile
    private var lastProgressAt = 0L

    /**
     * 组主调用：监听 [port] 等对方连过来（0.0.0.0，所有网卡都能进）。重复调用是安全的。
     *
     * 不绑到 p2p 网卡上：模拟器的 Wi-Fi 走 wlan0，只绑 p2p 会让 wlan0 这边连不进来。
     */
    fun startServer() {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val s = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                server = s
                log("已监听 0.0.0.0:$port，等待对方连接…")
                while (isActive && !s.isClosed) {
                    val client = try {
                        s.accept()
                    } catch (e: Exception) {
                        if (isActive) log("监听结束：${e.message}")
                        break
                    }
                    try {
                        attach(client)
                    } catch (e: Exception) {
                        log("建立连接失败：${e.message}")
                        runCatching { client.close() }
                    }
                }
            } catch (e: Exception) {
                log("监听失败：${e.message}")
            }
        }
    }

    /**
     * 组员调用：先按 P2P 组主地址直连（真机 Wi-Fi Direct），
     * 连不上再扫描本机所在网段找监听端口（模拟器的共享 Wi-Fi 场景）。
     */
    fun connect(host: String) {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch(Dispatchers.IO) {
            repeat(P2P_CONNECT_ATTEMPTS) { attempt ->
                try {
                    attach(openSocket(host))
                    return@launch
                } catch (e: Exception) {
                    if (attempt == 0) log("正在连接 $host:$port …")
                    delay(P2P_RETRY_DELAY_MS)
                }
            }
            log("P2P 地址 $host 连不上，开始扫描局域网 $port 端口…")
            val found = scanLocalSubnet()
            if (found != null) {
                attach(found)
            } else {
                log("没有找到对端：确认两边都已连接、组主已经在监听")
            }
        }
    }

    private fun openSocket(host: String): Socket {
        val s = Socket()
        s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        return s
    }

    /** 并发扫描本机所在 /24 网段，谁在监听 [port] 就是谁。 */
    private suspend fun scanLocalSubnet(): Socket? = coroutineScope {
        val hosts = localSubnetHosts()
        val found = AtomicReference<Socket?>(null)
        hosts.map { candidate ->
            async(Dispatchers.IO) {
                if (found.get() != null) return@async
                val s = Socket()
                try {
                    s.connect(InetSocketAddress(candidate, port), SCAN_TIMEOUT_MS)
                    if (found.compareAndSet(null, s)) {
                        log("在 $candidate:$port 找到对端")
                        return@async
                    }
                } catch (_: Exception) {
                }
                runCatching { s.close() }
            }
        }.awaitAll()
        found.get()
    }

    /** 本机所有 IPv4 网卡所在 /24 的主机地址（排除自己）。 */
    private fun localSubnetHosts(): List<String> {
        val hosts = LinkedHashSet<String>()
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .forEach { nif ->
                    nif.inetAddresses.asSequence()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress }
                        .forEach { addr ->
                            val bytes = addr.address
                            val prefix = "${bytes[0].toInt() and 0xFF}.${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}"
                            for (i in 1..254) {
                                val host = "$prefix.$i"
                                if (host != addr.hostAddress) hosts.add(host)
                            }
                        }
                }
        }
        return hosts.toList()
    }

    /** 发一条文本；没连上或写失败返回 false。 */
    suspend fun sendText(text: String): Boolean = withContext(Dispatchers.IO) {
        val stream = out ?: return@withContext false
        writeLock.withLock {
            runCatching {
                val bytes = text.toByteArray(Charsets.UTF_8)
                stream.writeInt(TYPE_TEXT)
                stream.writeInt(0)
                stream.writeLong(bytes.size.toLong())
                stream.write(bytes)
                stream.flush()
            }.isSuccess
        }
    }

    /** 发一个文件；没连上或读写出错返回 false。 */
    suspend fun sendFile(file: File): Boolean = withContext(Dispatchers.IO) {
        val stream = out ?: return@withContext false
        if (!file.isFile) return@withContext false
        writeLock.withLock {
            runCatching {
                val nameBytes = file.name.toByteArray(Charsets.UTF_8)
                val total = file.length()
                stream.writeInt(TYPE_FILE)
                stream.writeInt(nameBytes.size)
                stream.write(nameBytes)
                stream.writeLong(total)

                file.inputStream().buffered().use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var sent = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        stream.write(buffer, 0, read)
                        sent += read
                        progress(sent, total)
                    }
                }
                stream.flush()
                log("已发送 ${file.name}（${formatSize(total)}）")
            }.isSuccess
        }
    }

    fun close() {
        serverJob?.cancel()
        serverJob = null
        connectJob?.cancel()
        connectJob = null
        runCatching { server?.close() }
        server = null
        closeConnection()
    }

    /** 当前是否已经连上。 */
    fun isConnected(): Boolean = socket?.isConnected == true && out != null

    private fun attach(s: Socket) {
        closeConnection()
        socket = s
        out = DataOutputStream(s.getOutputStream().buffered())
        log("已连接：${s.remoteSocketAddress}")
        startReadLoop(s)
    }

    private fun startReadLoop(s: Socket) {
        readJob = scope.launch(Dispatchers.IO) {
            var reason = "对端主动断开"
            try {
                val input = DataInputStream(s.getInputStream().buffered())
                while (isActive) {
                    val type = input.readInt()
                    val nameLength = input.readInt()
                    require(nameLength in 0..MAX_NAME_BYTES) { "文件名长度异常：$nameLength" }
                    val nameBytes = ByteArray(nameLength)
                    input.readFully(nameBytes)
                    val size = input.readLong()
                    require(size >= 0) { "数据长度异常：$size" }

                    when (type) {
                        TYPE_TEXT -> {
                            require(size <= MAX_TEXT_BYTES) { "文本过长：$size" }
                            val bytes = ByteArray(size.toInt())
                            input.readFully(bytes)
                            val text = String(bytes, Charsets.UTF_8)
                            log("收到消息：$text")
                            safeCall { onText(text) }
                        }

                        TYPE_FILE -> {
                            val rawName = String(nameBytes, Charsets.UTF_8)
                            val target = receiveFile(input, rawName, size)
                            log("收到文件：${target.name}（${formatSize(size)}）")
                            safeCall { onFile(target) }
                        }

                        else -> throw IllegalStateException("未知帧类型：$type")
                    }
                }
            } catch (e: EOFException) {
                // 正常关闭
            } catch (e: Exception) {
                reason = e.message ?: e.javaClass.simpleName
                if (isActive) log("接收出错：$reason")
            } finally {
                out = null
                runCatching { s.close() }
                log("连接已断开（$reason）")
            }
        }
    }

    private fun receiveFile(input: DataInputStream, rawName: String, size: Long): File {
        saveDir.mkdirs()
        val target = uniqueFile(rawName)
        target.outputStream().buffered().use { fileOut ->
            val buffer = ByteArray(BUFFER_SIZE)
            var received = 0L
            while (received < size) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), size - received).toInt())
                if (read < 0) throw EOFException("文件数据不完整")
                fileOut.write(buffer, 0, read)
                received += read
                progress(received, size)
            }
        }
        return target
    }

    private fun uniqueFile(rawName: String): File {
        val safeName = File(rawName).name.ifBlank { "received.bin" }
        val base = safeName.substringBeforeLast('.', safeName)
        val ext = safeName.substringAfterLast('.', "")
        var candidate = File(saveDir, safeName)
        var index = 1
        while (candidate.exists()) {
            val name = if (ext.isEmpty()) "$base($index)" else "$base($index).$ext"
            candidate = File(saveDir, name)
            index++
        }
        return candidate
    }

    private fun closeConnection() {
        readJob?.cancel()
        readJob = null
        runCatching { out?.close() }
        runCatching { socket?.close() }
        out = null
        socket = null
    }

    private fun progress(done: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (done == total || now - lastProgressAt >= PROGRESS_INTERVAL_MS) {
            lastProgressAt = now
            safeCall { onProgress(done, total) }
        }
    }

    private fun log(message: String) {
        safeCall { onLog(message) }
    }

    private inline fun safeCall(block: () -> Unit) {
        runCatching(block)
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    companion object {
        const val DEFAULT_PORT = 8894

        private const val TYPE_TEXT = 1
        private const val TYPE_FILE = 2
        private const val BUFFER_SIZE = 64 * 1024
        private const val MAX_NAME_BYTES = 512
        private const val MAX_TEXT_BYTES = 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 2000
        /** 先按 P2P 组主地址试几次，失败再扫局域网 */
        private const val P2P_CONNECT_ATTEMPTS = 2
        private const val P2P_RETRY_DELAY_MS = 300L
        private const val SCAN_TIMEOUT_MS = 250
        private const val PROGRESS_INTERVAL_MS = 100L
    }
}
