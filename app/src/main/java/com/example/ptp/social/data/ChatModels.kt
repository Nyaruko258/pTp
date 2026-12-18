package com.example.ptp.social.data

/** 群成员 */
data class Member(
    val id: String,
    val name: String,
    val address: String = ""
)

/** 消息类型 */
enum class MessageType { TEXT, VOICE, SYSTEM }

/** 一条聊天消息 */
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val type: MessageType,
    val text: String = "",
    val voicePath: String? = null,
    val durationMs: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val outgoing: Boolean = false
)

/** 会话列表项 */
data class Conversation(
    val id: String,
    val name: String,
    val isGroup: Boolean,
    val lastMessage: String = "",
    val lastTimestamp: Long = 0L,
    val unread: Int = 0
) {
    companion object {
        const val GROUP_ID = "group"
        const val GROUP_NAME = "群组聊天"
    }
}
