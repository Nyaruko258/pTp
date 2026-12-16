package com.example.ptp.ui.dashboard

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.ptp.MyApp
import com.example.ptp.R
import java.io.File

/**
 * 伴生模块 P2 · 数据看板
 * 独立 Activity：读取主 App 的 TransferStore / ChatStore 数据，绘制统计图表并导出 CSV。
 * 通过 FileProvider 把导出的文件分享给其他 App，完全独立可运行、可演示。
 */
class DashboardActivity : AppCompatActivity(R.layout.activity_dashboard) {

    private val container by lazy { (application as MyApp).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        findViewById<TextView>(R.id.dashboardBack).setOnClickListener { finish() }

        val records = container.transferStore.records.value
        val messages = container.chatStore.messages.value
        val summary = DashboardStats.summarize(records, messages)

        findViewById<TextView>(R.id.statTransfers).text = summary.transferCount.toString()
        findViewById<TextView>(R.id.statSuccessRate).text = "${summary.successRate}%"
        findViewById<TextView>(R.id.statBytes).text = formatBytes(summary.totalBytes)
        findViewById<TextView>(R.id.statMessages).text = summary.messageCount.toString()

        findViewById<TextView>(R.id.dashboardDetail).text = getString(
            R.string.dashboard_detail,
            summary.successCount, summary.failedCount, summary.runningCount,
            summary.sentCount, summary.receivedCount,
            summary.textCount, summary.fileCount,
            summary.voiceCount, summary.groupMessageCount, summary.privateMessageCount,
            summary.activePeerCount
        )

        val chart = findViewById<BarChartView>(R.id.dashboardChart)
        val points = DashboardStats.dailySeries(records, System.currentTimeMillis())
            .map { BarChartView.DayPoint(it.label, it.count) }
        val successColor = getColor(R.color.success)
        val errorColor = getColor(R.color.error)
        val warningColor = getColor(R.color.warning)
        val slices = DashboardStats.statusSplit(records).mapIndexed { index, (label, value) ->
            BarChartView.StatusSlice(
                label, value,
                when (index) { 0 -> successColor; 1 -> errorColor; else -> warningColor }
            )
        }
        chart.setData(points, slices)

        findViewById<Button>(R.id.exportTransfers).setOnClickListener {
            exportAndShare("transfers.csv", CsvExporter.transferCsv(records))
        }
        findViewById<Button>(R.id.exportChats).setOnClickListener {
            exportAndShare("chat_messages.csv", CsvExporter.chatCsv(messages))
        }
    }

    private fun exportAndShare(fileName: String, content: String) {
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        val ok = runCatching { file.writeText(content, Charsets.UTF_8) }.isSuccess
        if (!ok) {
            Toast.makeText(this, "导出失败，请重试", Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = try {
            FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        } catch (e: Exception) {
            Toast.makeText(this, "分享失败：${e.message}", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "导出 $fileName"))
        }.onFailure {
            Toast.makeText(this, "没有可处理 CSV 的应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
