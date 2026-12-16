package com.example.ptp.dashboard.data

import android.content.Context
import android.net.Uri

/**
 * 从主 App（pTp）读取传输记录：通过 ContentResolver 查询
 * pTp 暴露的 ContentProvider，拿到 JSON 后解析。
 */
object DashboardDataLoader {

    private const val TRANSFERS_URI = "content://com.example.ptp.provider/transfers"

    /** 读取主 App 的传输记录；失败返回空列表 */
    fun loadTransfers(context: Context): List<TransferRecord> = runCatching {
        val cursor = context.contentResolver.query(
            Uri.parse(TRANSFERS_URI), null, null, null, null
        )
        val json = cursor?.use {
            if (it.moveToFirst()) it.getString(0) else "[]"
        } ?: "[]"
        parseTransferRecords(json)
    }.getOrElse { emptyList() }
}
