package com.example.ptp.social.net

import com.example.ptp.social.data.Member
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/** 社交聊天协议帧 */
sealed interface ChatFrame {
    data class Join(val deviceId: String, val name: String) : ChatFrame
    data class Members(val list: List<Member>) : ChatFrame
    data class Text(
        val id: String,
        val fromId: String,
        val fromName: String,
        val targetId: String,
        val text: String,
        val timestamp: Long
    ) : ChatFrame
    data class Voice(
        val id: String,
        val fromId: String,
        val fromName: String,
        val targetId: String,
        val durationMs: Long,
        val audio: ByteArray,
        val timestamp: Long
    ) : ChatFrame
    data class Leave(val deviceId: String) : ChatFrame
    data object Ping : ChatFrame
}

/** 协议编解码：与传输层解耦，便于 JVM 单测 */
object ChatProtocol {
    const val PORT = 8896
    const val MAX_TEXT_BYTES = 64 * 1024
    const val MAX_VOICE_BYTES = 4 * 1024 * 1024

    private const val TYPE_JOIN = 1
    private const val TYPE_MEMBERS = 2
    private const val TYPE_TEXT = 3
    private const val TYPE_VOICE = 4
    private const val TYPE_LEAVE = 5
    private const val TYPE_PING = 6

    fun write(stream: OutputStream, frame: ChatFrame) {
        val out = stream as? DataOutputStream ?: DataOutputStream(stream)
        when (frame) {
            is ChatFrame.Join -> {
                out.writeInt(TYPE_JOIN)
                out.writeUTF(frame.deviceId)
                out.writeUTF(frame.name)
            }
            is ChatFrame.Members -> {
                out.writeInt(TYPE_MEMBERS)
                out.writeInt(frame.list.size)
                frame.list.forEach {
                    out.writeUTF(it.id)
                    out.writeUTF(it.name)
                    out.writeUTF(it.address)
                }
            }
            is ChatFrame.Text -> {
                out.writeInt(TYPE_TEXT)
                out.writeUTF(frame.id)
                out.writeUTF(frame.fromId)
                out.writeUTF(frame.fromName)
                out.writeUTF(frame.targetId)
                out.writeUTF(frame.text.take(MAX_TEXT_BYTES))
                out.writeLong(frame.timestamp)
            }
            is ChatFrame.Voice -> {
                out.writeInt(TYPE_VOICE)
                out.writeUTF(frame.id)
                out.writeUTF(frame.fromId)
                out.writeUTF(frame.fromName)
                out.writeUTF(frame.targetId)
                out.writeLong(frame.durationMs)
                require(frame.audio.size <= MAX_VOICE_BYTES) { "语音附件过大" }
                out.writeInt(frame.audio.size)
                out.write(frame.audio)
                out.writeLong(frame.timestamp)
            }
            is ChatFrame.Leave -> {
                out.writeInt(TYPE_LEAVE)
                out.writeUTF(frame.deviceId)
            }
            ChatFrame.Ping -> out.writeInt(TYPE_PING)
        }
        out.flush()
    }

    /** 读取一帧；对端正常关闭返回 null */
    fun read(stream: InputStream): ChatFrame? {
        val input = stream as? DataInputStream ?: DataInputStream(stream)
        val type = try {
            input.readInt()
        } catch (e: EOFException) {
            return null
        }
        return when (type) {
            TYPE_JOIN -> ChatFrame.Join(input.readUTF(), input.readUTF())
            TYPE_MEMBERS -> {
                val n = input.readInt().coerceIn(0, 64)
                ChatFrame.Members((0 until n).map { Member(input.readUTF(), input.readUTF(), input.readUTF()) })
            }
            TYPE_TEXT -> ChatFrame.Text(
                input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(),
                input.readUTF(), input.readLong()
            )
            TYPE_VOICE -> {
                val id = input.readUTF()
                val fromId = input.readUTF()
                val fromName = input.readUTF()
                val targetId = input.readUTF()
                val durationMs = input.readLong()
                val len = input.readInt().coerceIn(0, MAX_VOICE_BYTES)
                val audio = ByteArray(len).also { input.readFully(it) }
                ChatFrame.Voice(id, fromId, fromName, targetId, durationMs, audio, input.readLong())
            }
            TYPE_LEAVE -> ChatFrame.Leave(input.readUTF())
            TYPE_PING -> ChatFrame.Ping
            else -> throw IllegalStateException("未知社交帧类型：$type")
        }
    }
}
