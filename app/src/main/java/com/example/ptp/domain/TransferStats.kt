package com.example.ptp.domain

import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord

/** 传输历史汇总统计（用于历史页头部展示） */
data class TransferStats(
    val total: Int,
    val success: Int,
    val failed: Int,
    val totalBytes: Long
)

/** 从传输记录计算汇总（纯函数，可单测） */
fun computeTransferStats(records: List<TransferRecord>): TransferStats {
    var success = 0
    var failed = 0
    var bytes = 0L
    records.forEach { r ->
        when (r.status) {
            Status.SUCCESS -> success++
            Status.FAILED -> failed++
            Status.RUNNING -> Unit
        }
        bytes += r.sizeBytes
    }
    return TransferStats(
        total = records.size,
        success = success,
        failed = failed,
        totalBytes = bytes
    )
}
