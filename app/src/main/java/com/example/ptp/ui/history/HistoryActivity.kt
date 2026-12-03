package com.example.ptp.ui.history

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.data.StoreState
import com.example.ptp.domain.TransferPlanner
import com.example.ptp.ui.common.StateOverlay
import com.example.ptp.ui.common.viewModelFactory
import com.example.ptp.ui.detail.TransferDetailActivity
import kotlinx.coroutines.launch

/**
 * 传输历史列表（列表 → 详情 的入口）。
 */
class HistoryActivity : AppCompatActivity(R.layout.activity_history) {

    private val container by lazy { (application as MyApp).container }

    private val viewModel: HistoryViewModel by viewModels {
        viewModelFactory { HistoryViewModel(container) }
    }

    private val adapter = HistoryAdapter { record ->
        startActivity(
            Intent(this, TransferDetailActivity::class.java)
                .putExtra(TransferDetailActivity.EXTRA_RECORD_ID, record.id)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val list = findViewById<RecyclerView>(R.id.historyList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))

        val overlay = findViewById<StateOverlay>(R.id.stateOverlay)
        val statsView = findViewById<TextView>(R.id.statsSummary)
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.clearHistory).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("清空历史")
                .setMessage("确定删除所有传输记录吗？")
                .setPositiveButton("删除") { _, _ -> viewModel.clear() }
                .setNegativeButton("取消", null)
                .show()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.records.collect { records ->
                        adapter.submitList(records)
                        val state = viewModel.state.value
                        when {
                            state is StoreState.Loading -> overlay.showLoading("正在读取历史…")
                            state is StoreState.Error -> overlay.showError(state.message, "重试") {
                                viewModel.refresh()
                            }
                            records.isEmpty() -> overlay.showEmpty("还没有传输记录", "刷新") {
                                viewModel.refresh()
                            }
                            else -> overlay.hide()
                        }
                    }
                }
                launch {
                    viewModel.state.collect { state ->
                        when (state) {
                            is StoreState.Loading -> overlay.showLoading("正在读取历史…")
                            is StoreState.Error -> overlay.showError(state.message, "重试") {
                                viewModel.refresh()
                            }
                            is StoreState.Ready -> if (viewModel.records.value.isEmpty()) {
                                overlay.showEmpty("还没有传输记录", "刷新") { viewModel.refresh() }
                            } else {
                                overlay.hide()
                            }
                        }
                    }
                }
                launch {
                    viewModel.stats.collect { stats ->
                        if (stats.total == 0) {
                            statsView.visibility = View.GONE
                        } else {
                            statsView.visibility = View.VISIBLE
                            statsView.text = "共 ${stats.total} 条 · 成功 ${stats.success} · 失败 ${stats.failed}" +
                                    " · 传输 ${TransferPlanner.humanSize(stats.totalBytes)}"
                        }
                    }
                }
            }
        }
    }
}
