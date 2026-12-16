package com.example.ptp.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import java.io.File

/**
 * 数据看板伴生模块的数据源：向独立 dashboard app 暴露本机传输记录。
 *
 * 以 JSON 形式通过 ContentResolver.query 返回，供跨应用读取；
 * 使用 signature 级权限保护，只有与本 App 同签名的伴生应用才能访问。
 */
class TransferDataProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor = MatrixCursor(arrayOf("json")).apply {
        addRow(arrayOf(readTransfersJson()))
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private fun readTransfersJson(): String {
        val dir = context?.filesDir ?: return "[]"
        val file = File(dir, "transfers.json")
        return if (file.exists()) file.readText(Charsets.UTF_8) else "[]"
    }

    companion object {
        const val AUTHORITY = "com.example.ptp.provider"
        const val TRANSFERS_URI = "content://$AUTHORITY/transfers"
    }
}
