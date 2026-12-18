package com.example.ptp.social.net

import com.example.ptp.social.data.Member
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** 社交协议帧编解码往返测试 */
class ChatProtocolTest {

    @Test
    fun textFrameRoundTrip() {
        val frame = ChatFrame.Text("m1", "a", "设备A", "b", "你好世界", 123456L)
        assertEquals(frame, roundTrip(frame))
    }

    @Test
    fun joinFrameRoundTrip() {
        val frame = ChatFrame.Join("dev-1", "设备1")
        assertEquals(frame, roundTrip(frame))
    }

    @Test
    fun membersFrameRoundTrip() {
        val frame = ChatFrame.Members(
            listOf(Member("1", "A", "192.168.1.1"), Member("2", "B", ""))
        )
        assertEquals(frame, roundTrip(frame))
    }

    @Test
    fun voiceFrameRoundTrip() {
        val audio = ByteArray(256) { it.toByte() }
        val frame = ChatFrame.Voice("v1", "a", "A", "", 1500, audio, 789L)
        val read = roundTrip(frame) as ChatFrame.Voice
        assertEquals(frame.id, read.id)
        assertEquals(frame.fromId, read.fromId)
        assertEquals(frame.fromName, read.fromName)
        assertEquals(frame.targetId, read.targetId)
        assertEquals(frame.durationMs, read.durationMs)
        assertEquals(frame.timestamp, read.timestamp)
        assertArrayEquals(audio, read.audio)
    }

    @Test
    fun readReturnsNullOnEmptyStream() {
        assertNull(ChatProtocol.read(ByteArrayInputStream(ByteArray(0))))
    }

    private fun roundTrip(frame: ChatFrame): ChatFrame? {
        val out = ByteArrayOutputStream()
        ChatProtocol.write(out, frame)
        return ChatProtocol.read(ByteArrayInputStream(out.toByteArray()))
    }
}
