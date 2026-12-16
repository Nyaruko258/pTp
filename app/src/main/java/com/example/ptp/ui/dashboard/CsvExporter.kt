package com.example.ptp.ui.dashboard

import com.example.ptp.data.TransferRecord
import com.example.ptp.social.data.ChatMessage

/**
 * 数据看板的 CSV 导出：把主 App 的传输记录与聊天记录导出为可分享的 CSV。
 * 纯 Kotlin 实现，便于 JVM 单测。
 */
object CsvExporter {

    private fun escape(value: String?): String {
        val v = value ?: ""
        return if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else v
    }

    private fun header(vararg columns: String) = columns.joinToString(",") { escape(it) }

    private fun row(vararg values: Any?) = values.joinToString(",") { escape(it?.toString()) }

    fun transferCsv(records: List<TransferRecord>): String = buildString {
        appendLine(header("时间", "方向", "状态", "对象", "内容/文件名", "字节数", "SHA256"))
        records.sortedBy { it.startedAt }.forEach { r ->
            appendLine(
                row(
                    r.startedAt,
                    r.direction.name,
                    r.status.name,
                    r.peerName,
                    r.fileName.ifBlank { r.textContent ?: "" },
                    r.sizeBytes,
                    r.sha256 ?: ""
                )
            )
        }
    }

    fun chatCsv(messages: List<ChatMessage>): String = buildString {
        appendLine(header("时间", "会话", "发送者", "类型", "内容", "时长毫秒", "方向"))
        messages.sortedBy { it.timestamp }.forEach { m ->
            appendLine(
                row(
                    m.timestamp,
                    m.conversationId,
                    m.senderName,
                    m.type.name,
                    if (m.type.name == "VOICE") "[语音]" else m.text,
                    m.durationMs,
                    if (m.outgoing) "发送" else "接收"
                )
            )
        }
    }
}
