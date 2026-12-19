package com.example.ptp.social.net

import com.example.ptp.AppContainer
import com.example.ptp.social.audio.VoiceFiles
import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.Conversation
import com.example.ptp.social.data.Member
import com.example.ptp.social.data.MessageType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 社交中枢：根据 P2P 角色自动成为 hub（GO）或客户端（成员），
 * 统一处理消息收发的本地记录与成员列表。
 */
class ChatController(private val container: AppContainer) {

    private val _members = MutableStateFlow<List<Member>>(emptyList())
    val members: StateFlow<List<Member>> = _members.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _role = MutableStateFlow("未连接")
    val role: StateFlow<String> = _role.asStateFlow()

    private var server: ChatServer? = null
    private var client: ChatClient? = null
    private var clientHost: String? = null

    /** 手动直连模式：为 true 时忽略 Wi-Fi Direct 组网状态，避免覆盖手动启动的角色 */
    @Volatile
    private var manualMode = false

    /** 单机演示模式：本机发消息后自动生成「演示对端」回复，供一台设备录制演示视频 */
    @Volatile
    private var demoMode = false

    private val selfId: String
        get() = container.settingsStore.settings.value.deviceId

    private val selfName: String
        get() = container.settingsStore.settings.value.deviceName

    /** 启动：根据当前组网状态决定角色 */
    fun start() {
        container.appScope.launch {
            container.peerStore.connectionFlow.collect { connection ->
                if (manualMode) return@collect
                when {
                    connection?.groupFormed == true && connection.isGroupOwner -> becomeHost()
                    connection?.groupFormed == true && connection.groupOwnerAddress != null ->
                        becomeClient(connection.groupOwnerAddress!!)
                    else -> stop()
                }
            }
        }
    }

    private fun becomeHost() {
        container.bindProcessToWlan()
        stopClient()
        if (server == null) {
            server = ChatServer(
                selfId = selfId,
                selfName = selfName,
                onFrame = ::onFrame,
                onMembers = { _members.value = it },
                bindAddr = container.wlanIp()
            ).also { it.start() }
        }
        _role.value = "群主（中心节点）"
        _connected.value = true
    }

    private fun becomeClient(host: String) {
        container.bindProcessToWlan()
        stopServer()
        // 组主地址变化（重新组网）时重建 client；否则复用，connect 内部会自动重连
        if (client == null || clientHost != host) {
            stopClient()
            clientHost = host
            client = ChatClient(
                host = host,
                selfId = selfId,
                selfName = selfName,
                onFrame = ::onFrame,
                onMembers = { _members.value = it }
            ).also { it.connect { ok -> _connected.value = ok } }
        }
        _role.value = "群成员"
    }

    fun sendText(targetId: String, text: String) {
        if (text.isBlank()) return
        val frame = ChatFrame.Text(
            id = UUID.randomUUID().toString(),
            fromId = selfId,
            fromName = selfName,
            targetId = targetId,
            text = text,
            timestamp = System.currentTimeMillis()
        )
        dispatch(frame)
    }

    fun sendVoice(targetId: String, audio: ByteArray, durationMs: Long) {
        val frame = ChatFrame.Voice(
            id = UUID.randomUUID().toString(),
            fromId = selfId,
            fromName = selfName,
            targetId = targetId,
            durationMs = durationMs,
            audio = audio,
            timestamp = System.currentTimeMillis()
        )
        dispatch(frame)
    }

    private fun dispatch(frame: ChatFrame) {
        val s = server
        if (s != null) {
            // hub 本机发送：publishFromSelf 内部已路由 + 记录本地
            s.publishFromSelf(frame)
        } else {
            // client 发送：写 socket 给 hub，并本地记录（否则自己的消息不可见）
            client?.send(frame)
            onFrame(frame)
        }
        if (demoMode) scheduleDemoReply(frame)
    }

    /** 演示模式：本机发消息后，延迟生成一条「演示对端」回复 */
    private fun scheduleDemoReply(frame: ChatFrame) {
        val replyText = when (frame) {
            is ChatFrame.Text -> "收到：${frame.text.take(20)}"
            is ChatFrame.Voice -> "收到你的语音（${VoiceFiles.formatDuration(frame.durationMs)}）"
            else -> return
        }
        container.appScope.launch {
            delay(900)
            onFrame(
                ChatFrame.Text(
                    id = UUID.randomUUID().toString(),
                    fromId = "demo-peer",
                    fromName = "演示对端",
                    targetId = "",
                    text = replyText,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * 收到/本机发出的消息：写入本地会话。
     * hub 会看到所有转发的帧，但只应记录自己参与的消息（群聊或发给自己的私聊），
     * 避免把他人私聊记到本机。
     */
    private fun onFrame(frame: ChatFrame) {
        val target = when (frame) {
            is ChatFrame.Text -> frame.targetId
            is ChatFrame.Voice -> frame.targetId
            else -> return
        }
        val fromSelf = when (frame) {
            is ChatFrame.Text -> frame.fromId == selfId
            is ChatFrame.Voice -> frame.fromId == selfId
            else -> false
        }
        if (!fromSelf && target.isNotEmpty() && target != selfId) return

        when (frame) {
            is ChatFrame.Text -> {
                val outgoing = frame.fromId == selfId
                val conversationId = if (frame.targetId.isEmpty()) {
                    Conversation.GROUP_ID
                } else {
                    if (outgoing) frame.targetId else frame.fromId
                }
                container.chatStore.add(
                    ChatMessage(
                        id = frame.id,
                        conversationId = conversationId,
                        senderId = frame.fromId,
                        senderName = frame.fromName,
                        type = MessageType.TEXT,
                        text = frame.text,
                        timestamp = frame.timestamp,
                        outgoing = outgoing
                    )
                )
            }
            is ChatFrame.Voice -> {
                val outgoing = frame.fromId == selfId
                val path = saveVoice(frame.id, frame.audio)
                val conversationId = if (frame.targetId.isEmpty()) {
                    Conversation.GROUP_ID
                } else {
                    if (outgoing) frame.targetId else frame.fromId
                }
                container.chatStore.add(
                    ChatMessage(
                        id = frame.id,
                        conversationId = conversationId,
                        senderId = frame.fromId,
                        senderName = frame.fromName,
                        type = MessageType.VOICE,
                        voicePath = path,
                        durationMs = frame.durationMs,
                        timestamp = frame.timestamp,
                        outgoing = outgoing
                    )
                )
            }
            else -> Unit
        }
    }

    private fun saveVoice(id: String, audio: ByteArray): String {
        val dir = container.voiceDir().apply { mkdirs() }
        val file = java.io.File(dir, VoiceFiles.fileName(id))
        val ok = runCatching { file.writeBytes(audio) }.isSuccess
        return if (ok) file.absolutePath else ""
    }

    fun stop() {
        stopServer()
        stopClient()
        _connected.value = false
        _role.value = "未连接"
        _members.value = emptyList()
    }

    /** 显式断开：清理 hub/client，供 UI 主动断开使用 */
    fun disconnect() {
        manualMode = false
        demoMode = false
        stop()
    }

    /** 手动启动为群主（局域网直连/演示模式，绕过 Wi-Fi Direct 组网） */
    fun startAsHost() {
        println("ChatController: startAsHost 调用")
        manualMode = true
        demoMode = false
        becomeHost()
    }

    /** 手动连接群主（局域网直连/演示模式），host 为群主 IP，传空串则走局域网扫描兜底 */
    fun startAsClient(host: String) {
        println("ChatController: startAsClient 调用 host=$host")
        manualMode = true
        demoMode = false
        becomeClient(host)
    }

    /** 单机演示模式：本机作为群主 + 虚拟「演示对端」成员，发消息后自动回复 */
    fun startDemo() {
        println("ChatController: startDemo 调用")
        manualMode = true
        demoMode = true
        stopClient()
        if (server == null) {
            server = ChatServer(
                selfId = selfId,
                selfName = selfName,
                onFrame = ::onFrame,
                onMembers = { }
            ).also { it.start() }
        }
        _role.value = "群主（演示）"
        _connected.value = true
        _members.value = listOf(Member("demo-peer", "演示对端", "127.0.0.1"))
    }

    private fun stopServer() {
        server?.close()
        server = null
    }

    private fun stopClient() {
        client?.close()
        client = null
    }
}
