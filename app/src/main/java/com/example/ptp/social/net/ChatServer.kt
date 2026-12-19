package com.example.ptp.social.net

import com.example.ptp.social.data.Member
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * 社交 hub（运行在 Group Owner 上）：接受多个成员 TCP 连接，维护成员表，
 * 并按 targetId 路由消息：空=群聊广播，非空=仅投递给指定成员。
 */
class ChatServer(
    private val port: Int = ChatProtocol.PORT,
    private val selfId: String,
    private val selfName: String,
    private val onFrame: (ChatFrame) -> Unit,
    private val onMembers: (List<Member>) -> Unit,
    private val bindAddr: String? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    private var server: ServerSocket? = null

    /** deviceId -> 客户端连接 */
    private val clients = ConcurrentHashMap<String, Conn>()

    private class Conn(val socket: Socket, val out: DataOutputStream, val member: Member) {
        val writeLock = Any()
    }

    fun start() {
        if (serverJob?.isActive == true) return
        serverJob = serverScope.launch(Dispatchers.IO) {
            runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    // 无指定地址时用通配端口构造（等价 0.0.0.0，绑定所有接口）
                    if (bindAddr != null) bind(InetSocketAddress(bindAddr, port))
                    else bind(InetSocketAddress(port))
                }
            }.onSuccess { socket ->
                android.util.Log.i("ChatServer", "已在端口 $port 监听")
                server = socket
                notifyMembers()
                while (serverScope.isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    serverScope.launch(Dispatchers.IO) { handle(client) }
                }
            }.onFailure {
                android.util.Log.e("ChatServer", "bind 失败", it)
            }
        }
    }

    private fun handle(socket: Socket) {
        val out = DataOutputStream(socket.getOutputStream())
        val input = DataInputStream(socket.getInputStream())
        var id: String? = null
        try {
            while (serverScope.isActive && !socket.isClosed) {
                val frame = ChatProtocol.read(input) ?: break
                when (frame) {
                    is ChatFrame.Join -> {
                        id = frame.deviceId
                        clients[id] = Conn(socket, out, Member(frame.deviceId, frame.name, ""))
                        sendTo(clients[id]!!, ChatFrame.Members(members()))
                        notifyMembers()
                    }
                    is ChatFrame.Text, is ChatFrame.Voice -> {
                        route(frame, excludeId = id)
                        onFrame(frame)
                    }
                    is ChatFrame.Leave -> {
                        if (id != null) clients.remove(id)
                        notifyMembers()
                    }
                    ChatFrame.Ping -> Unit
                    is ChatFrame.Members -> Unit
                }
            }
        } catch (_: Exception) {
        } finally {
            id?.let { clients.remove(it) }
            runCatching { socket.close() }
            notifyMembers()
        }
    }

    /** hub 本机（GO）发出的消息：投递给所有相关成员，并回调本地记录 */
    fun publishFromSelf(frame: ChatFrame) {
        route(frame, excludeId = null)
        onFrame(frame)
    }

    private fun route(frame: ChatFrame, excludeId: String?) {
        when (frame) {
            is ChatFrame.Text -> {
                if (frame.targetId.isEmpty()) {
                    clients.forEach { (id, conn) -> if (id != excludeId) sendTo(conn, frame) }
                } else {
                    clients[frame.targetId]?.let { sendTo(it, frame) }
                }
            }
            is ChatFrame.Voice -> {
                if (frame.targetId.isEmpty()) {
                    clients.forEach { (id, conn) -> if (id != excludeId) sendTo(conn, frame) }
                } else {
                    clients[frame.targetId]?.let { sendTo(it, frame) }
                }
            }
            else -> Unit
        }
    }

    fun members(): List<Member> =
        listOf(Member(selfId, selfName, "本机")) + clients.values.map { it.member }

    private fun notifyMembers() = onMembers(members())

    private fun sendTo(conn: Conn, frame: ChatFrame) {
        synchronized(conn.writeLock) { runCatching { ChatProtocol.write(conn.out, frame) } }
    }

    fun close() {
        serverJob?.cancel()
        serverJob = null
        runCatching { server?.close() }
        server = null
        clients.values.forEach { runCatching { it.socket.close() } }
        clients.clear()
        serverScope.cancel()
    }
}
