package com.example.ptp.ui.dashboard

import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.Conversation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 单日传输统计点 */
data class DayPoint(
    val label: String,
    val count: Int,
    val bytes: Long
)

/** 看板汇总数据：完全由主 App 的传输记录 + 聊天记录派生 */
data class DashboardSummary(
    val transferCount: Int,
    val successCount: Int,
    val failedCount: Int,
    val runningCount: Int,
    val successRate: Int,
    val totalBytes: Long,
    val sentCount: Int,
    val receivedCount: Int,
    val textCount: Int,
    val fileCount: Int,
    val messageCount: Int,
    val voiceCount: Int,
    val groupMessageCount: Int,
    val privateMessageCount: Int,
    val activePeerCount: Int
)

/**
 * 数据看板的纯统计逻辑（不依赖 Android），便于 JVM 单元测试。
 * 所有数据来自主 App 已有的 Store，本模块只读、不修改主数据。
 */
object DashboardStats {

    fun summarize(records: List<TransferRecord>, messages: List<ChatMessage>): DashboardSummary {
        val success = records.count { it.status == Status.SUCCESS }
        val failed = records.count { it.status == Status.FAILED }
        val running = records.count { it.status == Status.RUNNING }
        return DashboardSummary(
            transferCount = records.size,
            successCount = success,
            failedCount = failed,
            runningCount = running,
            successRate = if (records.isEmpty()) 0 else success * 100 / records.size,
            totalBytes = records.filter { it.status == Status.SUCCESS }.sumOf { it.sizeBytes },
            sentCount = records.count { it.direction == Direction.SEND },
            receivedCount = records.count { it.direction == Direction.RECEIVE },
            textCount = records.count { it.isText() },
            fileCount = records.count { !it.isText() },
            messageCount = messages.size,
            voiceCount = messages.count { it.type.name == "VOICE" },
            groupMessageCount = messages.count { it.conversationId == Conversation.GROUP_ID },
            privateMessageCount = messages.count { it.conversationId != Conversation.GROUP_ID },
            activePeerCount = (records.map { it.peerAddress } + messages.map { it.senderId })
                .filter { it.isNotBlank() }.toSet().size
        )
    }

    /** 最近 [days] 天的传输量（按本地时区自然日聚合），用于柱状图 */
    fun dailySeries(records: List<TransferRecord>, nowMillis: Long, days: Int = 7): List<DayPoint> {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val start = today.minusDays(days - 1L)
        return (0 until days).map { offset ->
            val date = start.plusDays(offset.toLong())
            val dayRecords = records.filter { record ->
                Instant.ofEpochMilli(record.startedAt).atZone(zone).toLocalDate() == date
            }
            DayPoint(
                label = "${date.monthValue}/${date.dayOfMonth}",
                count = dayRecords.size,
                bytes = dayRecords.sumOf { it.sizeBytes }
            )
        }
    }

    /** 传输状态分布，用于环形图：成功 / 失败 / 进行中 */
    fun statusSplit(records: List<TransferRecord>): List<Pair<String, Int>> = listOf(
        "成功" to records.count { it.status == Status.SUCCESS },
        "失败" to records.count { it.status == Status.FAILED },
        "进行中" to records.count { it.status == Status.RUNNING }
    )
}
