package com.example.ptp.data

/** 传输方向 */
enum class Direction { SEND, RECEIVE }

/** 传输状态 */
enum class Status { RUNNING, SUCCESS, FAILED }

/**
 * 一条传输记录（持久化到 JSON 文件，历史列表/详情页都读它）。
 */
data class TransferRecord(
    val id: String,
    val peerName: String,
    val peerAddress: String,
    val fileName: String,
    val sizeBytes: Long,
    val transmittedBytes: Long,
    val direction: Direction,
    val status: Status,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val sha256: String? = null,
    val error: String? = null,
    /** 文本消息的内容（文件传输时为 null） */
    val textContent: String? = null,
    /** 本次传输起点已存在的字节数（断点续传偏移，0 表示全新传输） */
    val resumedBytes: Long = 0
) {
    val progress: Int
        get() = if (sizeBytes <= 0L) 0
        else ((transmittedBytes * 100) / sizeBytes).toInt().coerceIn(0, 100)

    val durationMs: Long
        get() = (finishedAt ?: System.currentTimeMillis()) - startedAt

    /** 断点续传起点百分比（0~100，无续传为 0） */
    val resumePercent: Int
        get() = if (sizeBytes <= 0L) 0 else ((resumedBytes * 100) / sizeBytes).toInt().coerceIn(0, 100)

    /** 文本消息记录用 textContent 区分，文件传输时为 null */
    fun isText(): Boolean = textContent != null
}
