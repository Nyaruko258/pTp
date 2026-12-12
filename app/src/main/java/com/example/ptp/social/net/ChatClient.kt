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
    @Volatile private var closing = false
    private var socket: Socket? = null
    private var out: DataOutputStream? = null
    private var readJob: Job? = null
    private var pingJob: Job? = null
    private val writeLock = Any()

    private companion object {
        const val CONNECT_TIMEOUT_MS = 3000
        const val CONNECT_RETRY_DELAY_MS = 1000L
        const val RECONNECT_DELAY_MS = 3000L
    }

    val connected: Boolean get() = socket?.isConnected == true && out != null

    fun connect(onResult: (Boolean) -> Unit = {}) {
        if (closing) return
        if (readJob?.isActive == true) return
        readJob = clientScope.launch(Dispatchers.IO) {
            // 持续连接：连上后进入读写循环，断开/失败后自动重连，直到 close()
            while (!closing) {
                val s = connectOnce()
                if (s == null) {
                    onResult(false)
                    delay(RECONNECT_DELAY_MS)
                    continue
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
                // 意外断开：通知并自动重连
                if (closing) return@launch
                onResult(false)
                delay(RECONNECT_DELAY_MS)
            }
        }
    }

    /** 单次连接（快速重试若干次，首次连接时 hub 可能尚未就绪） */
    private suspend fun connectOnce(): Socket? {
        repeat(5) { attempt ->
            runCatching {
                Socket().also { it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS) }
            }.onSuccess { return it }
            if (attempt < 4) delay(CONNECT_RETRY_DELAY_MS)
        }
        return null
    }

    fun send(frame: ChatFrame) {
        val stream = out ?: return
        synchronized(writeLock) { runCatching { ChatProtocol.write(stream, frame) } }
    }

    fun close() {
        closing = true
        pingJob?.cancel()
        readJob?.cancel()
        runCatching { socket?.close() }
        socket = null
        out = null
        clientScope.cancel()
    }
}
