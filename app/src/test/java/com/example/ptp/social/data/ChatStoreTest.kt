package com.example.ptp.social.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 聊天记录存储测试 */
class ChatStoreTest {

    @Test
    fun conversationsUseConversationIdNotMessageId() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File.createTempFile("chat-store", ".json")
        val store = ChatStore(file, scope)
        try {
            store.add(
                ChatMessage(
                    id = "msg-group", conversationId = Conversation.GROUP_ID,
                    senderId = "a", senderName = "A", type = MessageType.TEXT,
                    text = "群消息", timestamp = 100
                )
            )
            store.add(
                ChatMessage(
                    id = "msg-peer", conversationId = "peer-1",
                    senderId = "a", senderName = "A", type = MessageType.TEXT,
                    text = "私聊", timestamp = 200, outgoing = true
                )
            )
            val convs = store.conversations(emptyList())
            // 会话 id 必须是 conversationId，而不是最后一条消息的 id
            assertEquals(setOf(Conversation.GROUP_ID, "peer-1"), convs.map { it.id }.toSet())
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test
    fun historyFiltersByConversation() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File.createTempFile("chat-store2", ".json")
        val store = ChatStore(file, scope)
        try {
            store.add(
                ChatMessage("m1", "peer-1", "a", "A", MessageType.TEXT, "one", timestamp = 100)
            )
            store.add(
                ChatMessage("m2", "peer-2", "a", "A", MessageType.TEXT, "two", timestamp = 200)
            )
            val history = store.history("peer-1")
            assertEquals(1, history.size)
            assertEquals("one", history.first().text)
        } finally {
            scope.cancel()
            file.delete()
        }
    }
}
