package com.example.ptp.social.net

import com.example.ptp.social.data.Member
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 社交客户端（运行在成员设备上）：连接 hub，收发消息，维护成员列表。
 */
class ChatClient(
    private val host: String,
    private val port: Int = ChatProtocol.PORT,
    private val selfId: String,
    private val selfName: String,
    private val onFrame: (ChatFrame) -> Unit,
    private val onMembers: (List<Member>) -> Unit,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val clientScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: Socket? = null
    private var out: DataOutputStream? = null
    private var readJob: Job? = null
    private var pingJob: Job? = null
    private val writeLock = Any()

    private companion object {
        const val CONNECT_ATTEMPTS = 5
        const val CONNECT_TIMEOUT_MS = 3000
        const val CONNECT_RETRY_DELAY_MS = 1000L
    }

    val connected: Boolean get() = socket?.isConnected == true && out != null

    fun connect(onResult: (Boolean) -> Unit = {}) {
        if (readJob?.isActive == true) return
        readJob = clientScope.launch(Dispatchers.IO) {
            val s = connectWithRetry()
            if (s == null) {
                onResult(false)
                return@launch
            }
            socket = s
            out = DataOutputStream(s.getOutputStream())
            val input = DataInputStream(s.getInputStream())
            send(ChatFrame.Join(selfId, selfName))
            onResult(true)

            pingJob = clientScope.launch(Dispatchers.IO) {
                while (isActive) {
                    delay(15_000)
                    send(ChatFrame.Ping)
                }
            }

            try {
                while (clientScope.isActive && !s.isClosed) {
                    val frame = ChatProtocol.read(input) ?: break
                    when (frame) {
                        is ChatFrame.Members -> onMembers(frame.list)
                        is ChatFrame.Text, is ChatFrame.Voice -> onFrame(frame)
                        else -> Unit
                    }
                }
            } catch (_: Exception) {
            } finally {
                pingJob?.cancel()
                runCatching { s.close() }
                socket = null
                out = null
            }
        }
    }

    /** 连接 hub，带重试（首次连接时 hub 可能尚未就绪） */
    private suspend fun connectWithRetry(): Socket? {
        repeat(CONNECT_ATTEMPTS) { attempt ->
            runCatching {
                Socket().also { it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS) }
            }.onSuccess { return it }
            if (attempt < CONNECT_ATTEMPTS - 1) delay(CONNECT_RETRY_DELAY_MS)
        }
        return null
    }

    fun send(frame: ChatFrame) {
        val stream = out ?: return
        synchronized(writeLock) { runCatching { ChatProtocol.write(stream, frame) } }
    }

    fun close() {
        pingJob?.cancel()
        readJob?.cancel()
        runCatching { socket?.close() }
        socket = null
        out = null
        clientScope.cancel()
    }
}
