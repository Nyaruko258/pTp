package com.example.ptp.dashboard.ui

import com.example.ptp.dashboard.data.TransferRecord

/**
 * 数据看板的 CSV 导出：把主 App 的传输记录导出为可分享的 CSV。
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
}
