package com.example.ptp.ui.detail

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import com.example.ptp.domain.TransferPlanner
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 传输详情（列表 → 详情 的详情页）：展示完整信息，并可重新校验文件完整性。
 */
class TransferDetailActivity : AppCompatActivity(R.layout.activity_transfer_detail) {

    private val container by lazy { (application as MyApp).container }

    private val recordId: String by lazy {
        intent.getStringExtra(EXTRA_RECORD_ID).orEmpty()
    }

    private val viewModel: TransferDetailViewModel by viewModels {
        viewModelFactory { TransferDetailViewModel(container, recordId) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.verify).setOnClickListener { viewModel.verifyFile() }

        val verifyButton = findViewById<Button>(R.id.verify)
        val verifyResult = findViewById<TextView>(R.id.verifyResult)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.record.collect { record ->
                        if (record == null) {
                            findViewById<TextView>(R.id.detailStatus).text = "记录不存在或已被删除"
                            verifyButton.visibility = View.GONE
                        } else {
                            render(record)
                            verifyButton.visibility =
                                if (record.textContent != null) View.GONE else View.VISIBLE
                        }
                    }
                }
                launch {
                    viewModel.verify.collect { state ->
                        verifyResult.text = when (state) {
                            is VerifyState.Idle -> ""
                            is VerifyState.Running -> "正在校验…"
                            is VerifyState.Done -> state.message
                        }
                    }
                }
            }
        }
    }

    private fun render(record: TransferRecord) {
        val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        val statusView = findViewById<TextView>(R.id.detailStatus)
        statusView.text = when (record.status) {
            Status.SUCCESS -> "✓ 传输成功"
            Status.FAILED -> "✕ 传输失败"
            Status.RUNNING -> "传输中（${record.progress}%）"
        }
        statusView.setTextColor(
            ContextCompat.getColor(
                this,
                when (record.status) {
                    Status.SUCCESS -> R.color.success
                    Status.FAILED -> R.color.error
                    Status.RUNNING -> R.color.info
                }
            )
        )
        findViewById<TextView>(R.id.detailPeer).text =
            "对端：${record.peerName.ifBlank { "未知" }}（${record.peerAddress}）"
        findViewById<TextView>(R.id.detailFile).text = "内容：${record.fileName}"

        val resumeInfo = if (record.resumedBytes > 0) {
            " · 断点续传：从 ${record.resumePercent}% 起（已续 ${TransferPlanner.humanSize(record.resumedBytes)}）"
        } else ""

        findViewById<TextView>(R.id.detailSize).text =
            "大小：${TransferPlanner.humanSize(record.sizeBytes)}" +
                    if (record.status == Status.RUNNING) " · 已传 ${TransferPlanner.humanSize(record.transmittedBytes)}" else "" +
                    resumeInfo
        findViewById<TextView>(R.id.detailTime).text =
            "时间：${timeFormat.format(Date(record.startedAt))} · 耗时 ${TransferPlanner.humanDuration(record.durationMs)}"
        findViewById<TextView>(R.id.detailDirection).text =
            "方向：${if (record.direction == Direction.SEND) "发送" else "接收"}"

        val content = findViewById<TextView>(R.id.detailContent)
        if (record.textContent != null) {
            content.visibility = View.VISIBLE
            content.text = "文本内容：${record.textContent}"
        } else {
            content.visibility = View.GONE
        }

        findViewById<TextView>(R.id.detailSha).text =
            "SHA-256：${record.sha256 ?: "（无）"}"

        val error = findViewById<TextView>(R.id.detailError)
        if (record.error != null) {
            error.visibility = View.VISIBLE
            error.text = "错误：${record.error}"
        } else {
            error.visibility = View.GONE
        }
    }

    companion object {
        const val EXTRA_RECORD_ID = "extra_record_id"
    }
}
