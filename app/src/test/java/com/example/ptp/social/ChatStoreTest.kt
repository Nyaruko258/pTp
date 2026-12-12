package com.example.ptp.social

import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.ChatStore
import com.example.ptp.social.data.Conversation
import com.example.ptp.social.data.Member
import com.example.ptp.social.data.MessageType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChatStoreTest {

    private fun message(id: String, conv: String, text: String, ts: Long, outgoing: Boolean = false) =
        ChatMessage(id, conv, "dev-1", "我", MessageType.TEXT, text = text, timestamp = ts, outgoing = outgoing)

    @Test
    fun persistsAndReloadsMessages() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File.createTempFile("chat-store", ".json")
        file.delete()
        val store = ChatStore(file, scope)
        runBlocking {
            store.add(message("m1", Conversation.GROUP_ID, "大家好", 1000L, true))
            store.add(message("m2", "dev-2", "你好", 2000L))
            // 轮询等待落盘协程完成
            var reloaded: ChatStore? = null
            val deadline = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline) {
                delay(20)
                reloaded = ChatStore(file, scope).apply { load(); delay(20) }
                if (reloaded!!.messages.value.size == 2) break
            }
            assertEquals(2, reloaded!!.messages.value.size)
        }
        scope.cancel()
    }

    @Test
    fun derivesConversationsWithMemberNames() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = ChatStore(File.createTempFile("chat-derive", ".json"), scope)
        runBlocking {
            store.addAll(
                listOf(
                    message("m1", Conversation.GROUP_ID, "群消息1", 1000L, true),
                    message("m2", "dev-2", "私聊消息", 2000L),
                    message("m3", Conversation.GROUP_ID, "群消息2", 3000L)
                )
            )
            val convs = store.conversations(listOf(Member("dev-2", "小红")))
            assertEquals(2, convs.size)
            assertTrue(convs[0].isGroup)
            assertEquals("群消息2", convs[0].lastMessage)
            assertEquals("小红", convs[1].name)
            assertEquals(1, convs[1].unread)
        }
        scope.cancel()
    }
}
