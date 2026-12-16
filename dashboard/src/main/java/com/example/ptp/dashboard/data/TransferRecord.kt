package com.example.ptp.dashboard.data

import org.json.JSONArray

/** 传输方向 */
enum class Direction { SEND, RECEIVE }

/** 传输状态 */
enum class Status { RUNNING, SUCCESS, FAILED }

/**
 * 一条传输记录。字段与主 App（pTp）的 JSON 序列化格式保持一致，
 * 通过 ContentProvider 读取后解析得到。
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
    val textContent: String? = null,
    val resumedBytes: Long = 0
) {
    fun isText(): Boolean = textContent != null
}

/** 解析主 App 暴露的传输记录 JSON 数组 */
fun parseTransferRecords(json: String): List<TransferRecord> {
    if (json.isBlank()) return emptyList()
    val array = JSONArray(json)
    return (0 until array.length()).mapNotNull { i ->
        val o = array.optJSONObject(i) ?: return@mapNotNull null
        runCatching {
            TransferRecord(
                id = o.getString("id"),
                peerName = o.optString("peerName"),
                peerAddress = o.optString("peerAddress"),
                fileName = o.optString("fileName"),
                sizeBytes = o.optLong("sizeBytes"),
                transmittedBytes = o.optLong("transmittedBytes"),
                direction = Direction.valueOf(o.optString("direction", Direction.SEND.name)),
                status = Status.valueOf(o.optString("status", Status.SUCCESS.name)),
                startedAt = o.optLong("startedAt"),
                finishedAt = if (o.isNull("finishedAt")) null else o.optLong("finishedAt"),
                sha256 = if (o.isNull("sha256")) null else o.optString("sha256"),
                error = if (o.isNull("error")) null else o.optString("error"),
                textContent = if (o.isNull("textContent")) null else o.optString("textContent"),
                resumedBytes = o.optLong("resumedBytes")
            )
        }.getOrNull()
    }
}
