package com.example.ptp.composition

import com.example.ptp.domain.Crypto
import com.example.ptp.domain.HashUtil
import com.example.ptp.domain.TransferPlanner
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPair
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream

/**
 * 文件发送结果：是否成功 + 本次续传起点字节数（0 表示全新传输）。
 */
data class SendOutcome(val ok: Boolean, val resumedBytes: Long)

/**
 * P2P 组网之后的传输通道（一条 TCP 长连接，全双工）。
 *
 * 协议帧（DataStream）：
 *   TEXT        : len(Int) + UTF-8 文本
 *   FILE_OFFER  : nameLen + name + size(Long) + shaLen + sha
 *   FILE_CHUNK  : offset(Long) + len(Int) + bytes
 *   FILE_DONE   : -
 *   RESUME      : offset(Long)   ← 接收方告诉发送方从哪个字节续传
 *
 * 断点续传：接收方把未完成的文件写成 `<name>.part`，重连后根据它的长度回 RESUME(offset)，
 * 发送方 seek 到该偏移继续发，DONE 后校验 SHA-256 再改成正式文件名。
 */
class P2pTransfer(
    private val scope: CoroutineScope,
    private val saveDir: File,
    private val port: Int = DEFAULT_PORT,
    private val onLog: (String) -> Unit = {},
    private val onText: (String) -> Unit = {},
    private val onFileReceived: (file: File, sha256: String?, resumedBytes: Long) -> Unit = { _, _, _ -> },
    private val onSendProgress: (name: String, sent: Long, total: Long) -> Unit = { _, _, _ -> },
    private val onReceiveProgress: (name: String, received: Long, total: Long) -> Unit = { _, _, _ -> },
    /** 接收方是否接受某个文件（自动接收开关）；返回 false 则回 REJECT 帧 */
    private val shouldAccept: (fileName: String, size: Long) -> Boolean = { _, _ -> true },
    /** 加密握手后展示配对码，双方核对一致后由 UI 调用 [confirmPairing] */
    private val onPairCode: (String) -> Unit = {},
    /** 配对完成、传输已启用加密 */
    private val onPaired: () -> Unit = {},
    /** 是否启用加密握手（测试可关闭走明文） */
    private val encryptionEnabled: Boolean = true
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
    private var input: DataInputStream? = null

    @Volatile
    private var rawIn: InputStream? = null

    @Volatile
    private var rawOut: OutputStream? = null

    private var keyPair: KeyPair? = null

    @Volatile
    private var sharedSecret: ByteArray? = null

    @Volatile
    private var isServerSide = false

    @Volatile
    private var secure = false

    @Volatile
    private var pairingGate = CompletableDeferred<Unit>()

    @Volatile
    private var pendingResume: CompletableDeferred<Long?>? = null

    /** 接收中的文件状态 */
    private class Incoming(
        val name: String,
        val total: Long,
        val sha256: String?,
        val file: RandomAccessFile,
        var received: Long,
        val resumed: Long
    )

    @Volatile
    private var incoming: Incoming? = null

    @Volatile
    private var lastProgressAt = 0L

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
                        attach(client, asServer = true)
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

    /** 先连 P2P 组主地址；连不上就扫本机 /24 找监听端口（模拟器共享 Wi-Fi 场景）。 */
    fun connect(host: String) {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch(Dispatchers.IO) {
            repeat(P2P_ATTEMPTS) { attempt ->
                try {
                    attach(openSocket(host), asServer = false)
                    return@launch
                } catch (e: Exception) {
                    if (attempt == 0) log("正在连接 $host:$port …")
                    delay(P2P_RETRY_DELAY_MS)
                }
            }
            log("$host:$port 连不上，扫描局域网…")
            val found = scanLocalSubnet()
            if (found != null) attach(found, asServer = false) else log("没有找到对端，请确认两台设备都点了连接")
        }
    }

    fun connectLoopback() {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch(Dispatchers.IO) {
            try {
                attach(openSocket("127.0.0.1"), asServer = false)
                log("演示模式：已连到本机 127.0.0.1:$port")
            } catch (e: Exception) {
                log("演示模式连接失败：${e.message}")
            }
        }
    }

    fun isConnected(): Boolean = socket?.isConnected == true && out != null

    /** 发一条文本 */
    suspend fun sendText(text: String): Boolean = withContext(Dispatchers.IO) {
        val stream = out ?: return@withContext false
        writeLock.withLock {
            runCatching {
                val bytes = text.toByteArray(Charsets.UTF_8)
                stream.writeInt(TYPE_TEXT)
                stream.writeInt(bytes.size)
                stream.write(bytes)
                stream.flush()
            }.isSuccess
        }
    }

    /** 发一个文件（支持断点续传） */
    suspend fun sendFile(file: File): SendOutcome = withContext(Dispatchers.IO) {
        val stream = out ?: return@withContext SendOutcome(false, 0)
        if (!file.isFile) return@withContext SendOutcome(false, 0)

        val total = file.length()
        val name = file.name
        val sha = HashUtil.sha256(file)

        val resume = CompletableDeferred<Long?>()
        pendingResume = resume

        writeLock.withLock {
            runCatching {
                val nameBytes = name.toByteArray(Charsets.UTF_8)
                val shaBytes = (sha ?: "").toByteArray(Charsets.UTF_8)
                stream.writeInt(TYPE_FILE_OFFER)
                stream.writeInt(nameBytes.size)
                stream.write(nameBytes)
                stream.writeLong(total)
                stream.writeInt(shaBytes.size)
                stream.write(shaBytes)
                stream.flush()
            }.isSuccess
        }

        // 等接收方回报续传偏移；超时从 0 开始，收到 REJECT 则中止
        val result = withTimeoutOrNull(RESUME_WAIT_MS) { resume.await() }
        pendingResume = null
        if (result == REJECT_SENTINEL) {
            log("对方拒绝接收 $name")
            return@withContext SendOutcome(false, 0)
        }
        val offset = result ?: 0L
        if (offset > 0L) log("续传 $name：从 ${TransferPlanner.humanSize(offset)} 继续")

        var sent = offset
        val chunk = TransferPlanner.chunkSize(total)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            val buffer = ByteArray(chunk)
            while (sent < total) {
                val read = raf.read(buffer, 0, minOf(buffer.size.toLong(), total - sent).toInt())
                if (read < 0) break
                val ok = writeLock.withLock {
                    runCatching {
                        stream.writeInt(TYPE_FILE_CHUNK)
                        stream.writeLong(sent)
                        stream.writeInt(read)
                        stream.write(buffer, 0, read)
                        stream.flush()
                    }.isSuccess
                }
                if (!ok) {
                    log("发送中断：$name")
                    return@withContext SendOutcome(false, offset)
                }
                sent += read
                progress { onSendProgress(name, sent, total) }
            }
        }

        val done = writeLock.withLock {
            runCatching {
                stream.writeInt(TYPE_FILE_DONE)
                stream.flush()
            }.isSuccess
        }
        if (done) log("已发送 $name（${TransferPlanner.humanSize(total)}）")
        SendOutcome(done, offset)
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

    private fun attach(s: Socket, asServer: Boolean) {
        closeConnection()
        socket = s
        isServerSide = asServer
        secure = false
        sharedSecret = null
        rawIn = s.getInputStream()
        rawOut = s.getOutputStream()

        if (encryptionEnabled) {
            keyPair = Crypto.generateKeyPair()
            // 握手阶段设读超时，避免对端不确认配对时无限阻塞
            s.soTimeout = PAIR_TIMEOUT_MS
            val pub = keyPair!!.public.encoded
            val stream = DataOutputStream(rawOut)
            runCatching {
                stream.writeInt(TYPE_HELLO)
                stream.writeInt(pub.size)
                stream.write(pub)
                stream.flush()
            }
            log("已连接：${s.remoteSocketAddress}，正在交换密钥…")
        } else {
            input = DataInputStream(rawIn!!.buffered())
            out = DataOutputStream(rawOut!!.buffered())
            log("已连接：${s.remoteSocketAddress}")
        }
        startReadLoop(s)
    }

    private fun startReadLoop(s: Socket) {
        readJob = scope.launch(Dispatchers.IO) {
            var reason = "对端主动断开"
            try {
                if (encryptionEnabled) {
                    handshake()
                }
                val stream = input ?: return@launch
                while (isActive) {
                    when (val type = stream.readInt()) {
                        TYPE_TEXT -> {
                            val len = stream.readInt().coerceIn(0, MAX_TEXT_BYTES)
                            val bytes = ByteArray(len)
                            stream.readFully(bytes)
                            val text = String(bytes, Charsets.UTF_8)
                            log("收到消息：$text")
                            safe { onText(text) }
                        }

                        TYPE_FILE_OFFER -> {
                            val nameLen = stream.readInt()
                            require(nameLen in 0..MAX_NAME_BYTES) { "文件名长度异常：$nameLen" }
                            val nameBytes = ByteArray(nameLen)
                            stream.readFully(nameBytes)
                            val total = stream.readLong()
                            val shaLen = stream.readInt()
                            require(shaLen in 0..MAX_NAME_BYTES) { "校验串长度异常：$shaLen" }
                            val shaBytes = ByteArray(shaLen)
                            stream.readFully(shaBytes)
                            onFileOffer(
                                name = String(nameBytes, Charsets.UTF_8),
                                total = total,
                                sha = String(shaBytes, Charsets.UTF_8)
                            )
                        }

                        TYPE_FILE_CHUNK -> {
                            val offset = stream.readLong()
                            val len = stream.readInt()
                            require(len in 0..MAX_CHUNK_BYTES) { "分块长度异常：$len" }
                            val bytes = ByteArray(len)
                            stream.readFully(bytes)
                            onFileChunk(offset, bytes)
                        }

                        TYPE_FILE_DONE -> onFileDone()

                        TYPE_RESUME -> pendingResume?.complete(stream.readLong())

                        TYPE_REJECT -> pendingResume?.complete(REJECT_SENTINEL)

                        else -> throw IllegalStateException("未知帧类型：$type")
                    }
                }
            } catch (e: EOFException) {
                // 正常关闭
            } catch (e: Exception) {
                reason = e.message ?: e.javaClass.simpleName
                if (isActive) log("接收出错：$reason")
            } finally {
                runCatching { incoming?.file?.close() }
                incoming = null
                out = null
                input = null
                runCatching { s.close() }
                log("连接已断开（$reason）")
            }
        }
    }

    /** 加密握手：交换公钥 → 算共享密钥 → 展示配对码 → 双方确认 → 启用加密 */
    private suspend fun handshake() {
        val plainIn = DataInputStream(rawIn) // 非 buffered，避免预读导致流切换丢字节
        val type = plainIn.readInt()
        if (type != TYPE_HELLO) throw IllegalStateException("握手失败：期望 HELLO，实际 $type")
        val len = plainIn.readInt().coerceIn(0, MAX_KEY_BYTES)
        val pubBytes = ByteArray(len)
        plainIn.readFully(pubBytes)
        val peerPub = Crypto.decodePublicKey(pubBytes)
        val secret = Crypto.deriveSharedSecret(keyPair!!.private, peerPub)
        sharedSecret = secret
        val code = Crypto.pairCode(secret)
        log("配对码：$code")
        safe { onPairCode(code) }

        // 等对方确认配对
        val confirm = plainIn.readInt()
        if (confirm != TYPE_PAIR_CONFIRM) throw IllegalStateException("握手失败：期望配对确认，实际 $confirm")

        // 等本地确认（用户核对配对码后点确认）
        pairingGate.await()
        enableEncryption()
    }

    /** 双方都确认后，用共享密钥派生的 AES-CTR 流替换明文流 */
    private fun enableEncryption() {
        val secret = sharedSecret ?: return
        socket?.soTimeout = 0 // 握手完成，恢复无限超时
        val key = Crypto.deriveAesKey(secret)
        val (myDir, peerDir) = if (isServerSide) {
            Crypto.DIRECTION_A to Crypto.DIRECTION_B
        } else {
            Crypto.DIRECTION_B to Crypto.DIRECTION_A
        }
        val enc = Crypto.encryptCipher(key, Crypto.deriveIv(secret, myDir))
        val dec = Crypto.decryptCipher(key, Crypto.deriveIv(secret, peerDir))
        input = DataInputStream(CipherInputStream(rawIn, dec).buffered())
        out = DataOutputStream(CipherOutputStream(rawOut, enc).buffered())
        secure = true
        log("传输已加密")
        safe { onPaired() }
    }

    /** 用户核对配对码后确认，双方都确认后启用加密 */
    fun confirmPairing() {
        if (!encryptionEnabled || secure) return
        pairingGate.complete(Unit)
        val raw = rawOut ?: return
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    val stream = DataOutputStream(raw)
                    stream.writeInt(TYPE_PAIR_CONFIRM)
                    stream.flush()
                }
            }
        }
    }

    private suspend fun onFileOffer(name: String, total: Long, sha: String) {
        val safeName = File(name).name.ifBlank { "received.bin" }
        if (!shouldAccept(safeName, total)) {
            log("已拒绝接收 $safeName（自动接收已关闭）")
            sendReject()
            return
        }
        saveDir.mkdirs()
        val part = File(saveDir, "$safeName.part")
        val existing = if (part.exists()) part.length() else 0L
        val offset = TransferPlanner.resumeOffset(existing, total)
        if (offset == 0L) runCatching { part.delete() }
        val raf = RandomAccessFile(part, "rw").apply { seek(offset) }
        incoming = Incoming(safeName, total, sha.ifBlank { null }, raf, offset, offset)
        if (offset > 0) log("续传 $safeName：从 ${TransferPlanner.humanSize(offset)} 继续")
        sendResume(offset)
    }

    private fun onFileChunk(offset: Long, bytes: ByteArray) {
        val current = incoming ?: return
        if (offset != current.received) {
            log("分块偏移不匹配（期望 ${current.received}，实际 $offset），丢弃")
            return
        }
        current.file.write(bytes)
        current.received += bytes.size
        progress { onReceiveProgress(current.name, current.received, current.total) }
    }

    private fun onFileDone() {
        val current = incoming ?: return
        incoming = null
        runCatching { current.file.close() }
        val part = File(saveDir, "${current.name}.part")
        if (!part.exists()) return
        val ok = current.sha256 == null || HashUtil.matches(part, current.sha256)
        if (!ok) {
            log("校验失败：${current.name} 已保留 .part，下次可续传")
            return
        }
        val target = uniqueFile(current.name)
        if (part.renameTo(target)) {
            log("收到文件：${target.name}（${TransferPlanner.humanSize(current.total)}）")
            safe { onFileReceived(target, current.sha256, current.resumed) }
        } else {
            log("保存文件失败：${target.absolutePath}")
        }
    }

    private fun sendResume(offset: Long) {
        val stream = out ?: return
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    stream.writeInt(TYPE_RESUME)
                    stream.writeLong(offset)
                    stream.flush()
                }
            }
        }
    }

    private fun sendReject() {
        val stream = out ?: return
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                runCatching {
                    stream.writeInt(TYPE_REJECT)
                    stream.flush()
                }
            }
        }
    }

    private fun openSocket(host: String): Socket {
        val s = Socket()
        s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        return s
    }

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
                            val b = addr.address
                            val prefix = "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}"
                            for (i in 1..254) {
                                val host = "$prefix.$i"
                                if (host != addr.hostAddress) hosts.add(host)
                            }
                        }
                }
        }
        return hosts.toList()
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
        runCatching { incoming?.file?.close() }
        incoming = null
        runCatching { out?.close() }
        runCatching { socket?.close() }
        out = null
        input = null
        rawIn = null
        rawOut = null
        socket = null
        sharedSecret = null
        keyPair = null
        secure = false
        pairingGate = CompletableDeferred()
    }

    private fun progress(block: () -> Unit) {
        val now = System.currentTimeMillis()
        if (now - lastProgressAt >= PROGRESS_INTERVAL_MS) {
            lastProgressAt = now
            safe(block)
        }
    }

    private fun log(message: String) = safe { onLog(message) }

    private inline fun safe(block: () -> Unit) {
        runCatching(block)
    }

    companion object {
        const val DEFAULT_PORT = 8894

        private const val TYPE_TEXT = 1
        private const val TYPE_FILE_OFFER = 2
        private const val TYPE_FILE_CHUNK = 3
        private const val TYPE_FILE_DONE = 4
        private const val TYPE_RESUME = 5
        private const val TYPE_REJECT = 6
        private const val TYPE_HELLO = 7
        private const val TYPE_PAIR_CONFIRM = 8

        /** REJECT 帧通过 pendingResume 回传给发送方的哨兵值（偏移量恒 >= 0，-1 表示拒绝） */
        private const val REJECT_SENTINEL = -1L

        private const val MAX_TEXT_BYTES = 1024 * 1024
        private const val MAX_NAME_BYTES = 512
        private const val MAX_CHUNK_BYTES = 512 * 1024
        private const val MAX_KEY_BYTES = 2048
        private const val PAIR_TIMEOUT_MS = 60_000

        private const val CONNECT_TIMEOUT_MS = 2000
        private const val P2P_ATTEMPTS = 2
        private const val P2P_RETRY_DELAY_MS = 300L
        private const val SCAN_TIMEOUT_MS = 250
        private const val RESUME_WAIT_MS = 15_000L
        private const val PROGRESS_INTERVAL_MS = 80L
    }
}
