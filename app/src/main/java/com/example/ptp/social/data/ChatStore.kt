package com.example.ptp.social.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 聊天记录持久化：JSON 文件，按会话分组。
 * 数据量小，采用整体读写的简单策略（与 TransferStore 一致）。
 */
class ChatStore(
    private val file: File,
    private val scope: CoroutineScope
) {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    fun load() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (!file.exists()) emptyList() else parse(file.readText(Charsets.UTF_8))
            }.onSuccess { _messages.value = it.sortedBy { m -> m.timestamp } }
        }
    }

    fun add(message: ChatMessage) {
        _messages.value = (_messages.value + message).sortedBy { it.timestamp }
        persist()
    }

    fun addAll(list: List<ChatMessage>) {
        _messages.value = (_messages.value + list).distinctBy { it.id }.sortedBy { it.timestamp }
        persist()
    }

    fun clear() {
        _messages.value = emptyList()
        persist()
    }

    /** 由消息列表派生会话列表：按 conversationId 聚合，取最后一条消息 */
    fun conversations(members: List<Member>): List<Conversation> {
        val latest = LinkedHashMap<String, ChatMessage>()
        _messages.value.forEach { latest[it.conversationId] = it }
        return latest.values
            .sortedByDescending { it.timestamp }
            .map { m ->
                val isGroup = m.conversationId == Conversation.GROUP_ID
                val name = if (isGroup) Conversation.GROUP_NAME
                else members.firstOrNull { it.id == m.conversationId }?.name
                    ?: m.senderName.ifEmpty { m.conversationId }
                val unread = if (m.outgoing) 0 else _messages.value.count {
                    it.conversationId == m.conversationId && !it.outgoing
                }
                Conversation(m.conversationId, name, isGroup, m.text.ifBlank { "[语音]" }, m.timestamp, unread)
            }
    }

    fun history(id: String): List<ChatMessage> =
        _messages.value.filter { it.conversationId == id }

    private val writeMutex = Mutex()

    private fun persist() {
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock {
                val snapshot = _messages.value
                runCatching {
                    file.parentFile?.mkdirs()
                    file.writeText(toJson(snapshot).toString(), Charsets.UTF_8)
                }
            }
        }
    }

    private fun toJson(list: List<ChatMessage>): JSONArray {
        val array = JSONArray()
        list.forEach { m ->
            array.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("conversationId", m.conversationId)
                    put("senderId", m.senderId)
                    put("senderName", m.senderName)
                    put("type", m.type.name)
                    put("text", m.text)
                    put("voicePath", m.voicePath ?: JSONObject.NULL)
                    put("durationMs", m.durationMs)
                    put("timestamp", m.timestamp)
                    put("outgoing", m.outgoing)
                }
            )
        }
        return array
    }

    private fun parse(text: String): List<ChatMessage> {
        if (text.isBlank()) return emptyList()
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            runCatching {
                ChatMessage(
                    id = o.getString("id"),
                    conversationId = o.getString("conversationId"),
                    senderId = o.optString("senderId"),
                    senderName = o.optString("senderName"),
                    type = MessageType.valueOf(o.optString("type", MessageType.TEXT.name)),
                    text = o.optString("text"),
                    voicePath = if (o.isNull("voicePath")) null else o.optString("voicePath"),
                    durationMs = o.optLong("durationMs"),
                    timestamp = o.optLong("timestamp"),
                    outgoing = o.optBoolean("outgoing")
                )
            }.getOrNull()
        }
    }
}
