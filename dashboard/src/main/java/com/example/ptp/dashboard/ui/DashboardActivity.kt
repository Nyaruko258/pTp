package com.example.ptp.dashboard.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.ptp.dashboard.R
import com.example.ptp.dashboard.data.DashboardDataLoader
import com.example.ptp.dashboard.data.DashboardStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 数据看板（独立 app）：通过 ContentProvider 读取主 App（pTp）的传输记录，
 * 绘制统计图表并导出 CSV。与主 App 完全独立安装、独立运行。
 */
class DashboardActivity : AppCompatActivity(R.layout.activity_dashboard) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadAndRender()
    }

    private fun loadAndRender() {
        lifecycleScope.launch {
            val records = withContext(Dispatchers.IO) {
                DashboardDataLoader.loadTransfers(this@DashboardActivity)
            }
            if (records.isEmpty()) {
                findViewById<TextView>(R.id.dashboardDetail).text = getString(R.string.dashboard_empty)
            }
            render(records)
        }
    }

    private fun render(records: List<com.example.ptp.dashboard.data.TransferRecord>) {
        val summary = DashboardStats.summarize(records)

        findViewById<TextView>(R.id.statTransfers).text = summary.transferCount.toString()
        findViewById<TextView>(R.id.statSuccessRate).text = "${summary.successRate}%"
        findViewById<TextView>(R.id.statBytes).text = formatBytes(summary.totalBytes)
        findViewById<TextView>(R.id.statPeers).text = summary.activePeerCount.toString()

        findViewById<TextView>(R.id.dashboardDetail).text = getString(
            R.string.dashboard_detail,
            summary.successCount, summary.failedCount, summary.runningCount,
            summary.sentCount, summary.receivedCount,
            summary.textCount, summary.fileCount,
            summary.activePeerCount
        )

        val chart = findViewById<BarChartView>(R.id.dashboardChart)
        val points = DashboardStats.dailySeries(records, System.currentTimeMillis())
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
