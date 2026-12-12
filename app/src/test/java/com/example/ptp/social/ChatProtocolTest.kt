package com.example.ptp.social

import com.example.ptp.social.data.Member
import com.example.ptp.social.net.ChatFrame
import com.example.ptp.social.net.ChatProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ChatProtocolTest {

    private fun roundTrip(frame: ChatFrame): ChatFrame {
        val buffer = ByteArrayOutputStream()
        ChatProtocol.write(buffer, frame)
        return ChatProtocol.read(ByteArrayInputStream(buffer.toByteArray()))!!
    }

    @Test
    fun joinRoundTrip() {
        val decoded = roundTrip(ChatFrame.Join("dev-1", "小明"))
        assertEquals(ChatFrame.Join("dev-1", "小明"), decoded)
    }

    @Test
    fun textRoundTripWithChinese() {
        val frame = ChatFrame.Text("m1", "dev-1", "小明", "", "你好，群组！", 12345L)
        val decoded = roundTrip(frame) as ChatFrame.Text
        assertEquals("你好，群组！", decoded.text)
        assertEquals("", decoded.targetId)
        assertEquals(12345L, decoded.timestamp)
    }

    @Test
    fun voiceRoundTripKeepsBytesAndDuration() {
        val audio = ByteArray(2048) { it.toByte() }
        val decoded = roundTrip(
            ChatFrame.Voice("m2", "dev-2", "小红", "dev-1", 3600L, audio, 999L)
        ) as ChatFrame.Voice
        assertEquals("dev-1", decoded.targetId)
        assertEquals(3600L, decoded.durationMs)
        assertEquals(999L, decoded.timestamp)
        assertArrayEquals(audio, decoded.audio)
    }

    @Test
    fun membersRoundTrip() {
        val list = listOf(Member("a", "A", "192.168.1.2"), Member("b", "B", "192.168.1.3"))
        assertEquals(list, (roundTrip(ChatFrame.Members(list)) as ChatFrame.Members).list)
    }

    @Test
    fun pingAndEof() {
        assertEquals(ChatFrame.Ping, roundTrip(ChatFrame.Ping))
        assertNull(ChatProtocol.read(ByteArrayInputStream(ByteArray(0))))
    }
}
