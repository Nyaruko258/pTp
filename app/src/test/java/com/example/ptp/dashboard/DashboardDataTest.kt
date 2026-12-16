package com.example.ptp.dashboard

import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.MessageType
import com.example.ptp.ui.dashboard.CsvExporter
import com.example.ptp.ui.dashboard.DashboardStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit

/** 伴生模块 P2 数据看板：统计与 CSV 导出的 JVM 单测 */
class DashboardDataTest {

    private fun record(
        id: String, status: Status, bytes: Long, startedAt: Long,
        name: String = "peer-$id", direction: Direction = Direction.SEND
    ) = TransferRecord(
        id = id, peerName = name, peerAddress = "192.168.49.1",
        fileName = "", sizeBytes = bytes, transmittedBytes = bytes,
        direction = direction, status = status, startedAt = startedAt
    )

    @Test
    fun summarize_aggregates_transfers_and_chats() {
        val now = System.currentTimeMillis()
        val records = listOf(
            record("1", Status.SUCCESS, 1000L, now),
            record("2", Status.FAILED, 2000L, now, direction = Direction.RECEIVE),
            record("3", Status.SUCCESS, 3000L, now, name = "peer-2")
        )
        val messages = listOf(
            ChatMessage("m1", "group", "a", "A", MessageType.TEXT, "hello", timestamp = now),
            ChatMessage("m2", "group", "b", "B", MessageType.VOICE, durationMs = 3000, timestamp = now)
        )
        val s = DashboardStats.summarize(records, messages)
        assertEquals(3, s.transferCount)
        assertEquals(66, s.successRate) // 2/3 整数除法
        assertEquals(4000L, s.totalBytes) // 仅统计成功传输的字节数
        assertEquals(2, s.messageCount)
        assertEquals(1, s.voiceCount)
        assertEquals(2, s.groupMessageCount)
        assertEquals(0, s.privateMessageCount)
        assertEquals(3, s.activePeerCount) // 记录地址 192.168.49.1 + 发送者 a / b，共三个不同标识
    }

    @Test
    fun statusSplit_counts_each_status() {
        val now = System.currentTimeMillis()
        val records = listOf(
            record("1", Status.SUCCESS, 1L, now),
            record("2", Status.SUCCESS, 1L, now),
            record("3", Status.FAILED, 1L, now),
            record("4", Status.RUNNING, 1L, now)
        )
        val split = DashboardStats.statusSplit(records)
        assertEquals(listOf("成功" to 2, "失败" to 1, "进行中" to 1), split)
    }

    @Test
    fun dailySeries_covers_last_seven_days() {
        val now = System.currentTimeMillis()
        val today = record("today", Status.SUCCESS, 1L, now)
        val yesterday = record("y", Status.SUCCESS, 1L, now - ChronoUnit.DAYS.duration.toMillis())
        val series = DashboardStats.dailySeries(listOf(today, yesterday), now)
        assertEquals(7, series.size)
        assertEquals("${Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().monthValue}/${Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().dayOfMonth}",
            series.last().label)
        assertEquals(1, series.last().count)
        assertEquals(1, series[5].count)
    }

    @Test
    fun csv_escapes_commas_and_quotes() {
        val now = System.currentTimeMillis()
        val csv = CsvExporter.transferCsv(
            listOf(record("1", Status.SUCCESS, 10L, now, name = "张三,团队"))
        )
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("SHA256"))
        assertTrue(lines[1].contains("\"张三,团队\""))
    }

    @Test
    fun chatCsv_marks_voice_and_direction() {
        val now = System.currentTimeMillis()
        val csv = CsvExporter.chatCsv(
            listOf(ChatMessage("m1", "group", "a", "A", MessageType.VOICE, durationMs = 5000, timestamp = now, outgoing = true))
        )
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains("[语音]"))
        assertTrue(lines[1].contains("发送"))
    }
}
