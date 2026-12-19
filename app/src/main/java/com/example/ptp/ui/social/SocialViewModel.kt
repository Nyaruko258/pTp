package com.example.ptp.ui.social

import androidx.lifecycle.ViewModel
import com.example.ptp.AppContainer
import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.Conversation
import com.example.ptp.social.data.Member
import kotlinx.coroutines.flow.StateFlow

/** 社交模块共享 ViewModel：会话列表 + 消息收发 + 成员状态 */
class SocialViewModel(private val container: AppContainer) : ViewModel() {

    val messages: StateFlow<List<ChatMessage>> = container.chatStore.messages
    val members: StateFlow<List<Member>> = container.chatController.members
    val connected: StateFlow<Boolean> = container.chatController.connected
    val role: StateFlow<String> = container.chatController.role

    fun conversations(): List<Conversation> = container.chatStore.conversations(members.value)

    /** 可私聊的其他成员（排除本机） */
    fun others(): List<Member> =
        members.value.filter { it.id != container.settingsStore.settings.value.deviceId }

    fun history(conversationId: String): List<ChatMessage> =
        container.chatStore.history(conversationId)

    fun sendText(conversationId: String, text: String) {
        container.chatController.sendText(targetOf(conversationId), text)
    }

    fun sendVoice(conversationId: String, audio: ByteArray, durationMs: Long) {
        container.chatController.sendVoice(targetOf(conversationId), audio, durationMs)
    }

    /** 局域网直连：本机作为群主 */
    fun startAsHost() = container.chatController.startAsHost()

    /** 局域网直连：连接群主 */
    fun startAsClient(host: String) = container.chatController.startAsClient(host)

    /** 单机演示：本机群主 + 模拟对端自动回复 */
    fun startDemo() = container.chatController.startDemo()

    /** 会话 id -> 协议 targetId：群聊用空串表示广播，私聊用成员 id */
    private fun targetOf(conversationId: String): String =
        if (conversationId == Conversation.GROUP_ID) "" else conversationId

    fun voiceDir() = container.voiceDir()
}
