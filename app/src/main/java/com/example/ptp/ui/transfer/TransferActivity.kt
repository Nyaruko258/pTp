package com.example.ptp.ui.transfer

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.domain.TransferPlanner
import com.example.ptp.helper.PermissionHelper
import com.example.ptp.net.ConnectionState
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch

/**
 * 传输面板：发文本、发文件（含断点续传）、实时进度、日志。
 */
class TransferActivity : AppCompatActivity(R.layout.activity_transfer) {

    private val container by lazy { (application as MyApp).container }

    private val viewModel: TransferViewModel by viewModels {
        viewModelFactory { TransferViewModel(container) }
    }

    private val permissionHelper = PermissionHelper(this)

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        viewModel.sendFiles(uris)
    }

    private val clipboard: ClipboardManager
        get() = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private lateinit var statusView: TextView
    private lateinit var activeView: TextView
    private lateinit var progress: ProgressBar
    private lateinit var input: EditText
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var pairPanel: View
    private lateinit var pairCodeView: TextView
    private lateinit var demoModeButton: Button
    private lateinit var sendDemoFileButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        statusView = findViewById(R.id.transferStatus)
        activeView = findViewById(R.id.activeInfo)
        progress = findViewById(R.id.progress)
        input = findViewById(R.id.messageInput)
        logView = findViewById(R.id.logView)
        logScroll = findViewById(R.id.logScroll)
        pairPanel = findViewById(R.id.pairPanel)
        pairCodeView = findViewById(R.id.pairCode)
        demoModeButton = findViewById(R.id.demoMode)
        sendDemoFileButton = findViewById(R.id.sendDemoFile)

        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.confirmPair).setOnClickListener { viewModel.confirmPairing() }

        demoModeButton.setOnClickListener {
            if (viewModel.demoMode.value) viewModel.stopDemo() else viewModel.startDemo()
        }
        sendDemoFileButton.setOnClickListener { viewModel.sendDemoFile() }

        findViewById<Button>(R.id.sendMessage).setOnClickListener {
            val text = input.text.toString()
            if (text.isBlank()) return@setOnClickListener
            viewModel.sendText(text)
            input.setText("")
        }

        findViewById<Button>(R.id.sendFile).setOnClickListener {
            if (!viewModel.isConnected()) {
                Toast.makeText(this, "还没有连接，请先回到首页搜索并连接设备", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            runCatching { pickFiles.launch(arrayOf("*/*")) }
                .onFailure { Toast.makeText(this, "打不开文件选择器", Toast.LENGTH_SHORT).show() }
        }

        findViewById<Button>(R.id.sendClipboard).setOnClickListener {
            val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            when {
                text.isNullOrBlank() -> Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show()
                !viewModel.isConnected() -> Toast.makeText(this, "还没有连接", Toast.LENGTH_SHORT).show()
                else -> {
                    viewModel.sendText(text)
                    Toast.makeText(this, "已发送剪贴板文本", Toast.LENGTH_SHORT).show()
                }
            }
        }

        maybeRequestNotificationPermission()
        observe()
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !permissionHelper.isGranted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            // 拒绝也不影响传输，只是看不到前台服务的进度通知
            permissionHelper.requestNotificationsIfNeeded()
        }
    }

    private fun observe() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.connection.collect { state ->
                        statusView.text = when (state) {
                            is ConnectionState.Idle -> "未连接：请回到首页搜索设备"
                            is ConnectionState.Scanning -> "正在搜索…"
                            is ConnectionState.Connecting -> "正在连接 ${state.peerName}…"
                            is ConnectionState.Connected ->
                                "已连接 ${state.peerName}（${if (state.isGroupOwner) "组主" else "组员"}）"
                            is ConnectionState.Failed -> "连接失败：${state.message}"
                        }
                    }
                }
                launch {
                    viewModel.active.collect { active ->
                        if (active == null) {
                            progress.progress = 0
                            activeView.text = ""
                        } else {
                            val verb = if (active.receiving) "接收" else "发送"
                            progress.progress = active.percent
                            activeView.text = buildString {
                                append(verb).append(' ').append(active.name)
                                append(" · ").append(active.percent).append('%')
                                if (active.speedBytesPerSecond > 0) {
                                    append(" · ").append(TransferPlanner.humanSize(active.speedBytesPerSecond)).append("/s")
                                }
                                if (active.etaMillis > 0) {
                                    append(" · 剩 ").append(TransferPlanner.humanDuration(active.etaMillis))
                                }
                                append(" · ").append(TransferPlanner.humanSize(active.transferred))
                                append(" / ").append(TransferPlanner.humanSize(active.total))
                            }
                        }
                    }
                }
                launch {
                    viewModel.logs.collect { logs ->
                        logView.text = logs.joinToString("\n")
                        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
                    }
                }
                launch {
                    viewModel.messages.collect { message ->
                        Toast.makeText(this@TransferActivity, message, Toast.LENGTH_SHORT).show()
                    }
                }
                launch {
                    viewModel.pairCode.collect { code ->
                        if (code != null) {
                            pairPanel.visibility = View.VISIBLE
                            pairCodeView.text = code
                        }
                    }
                }
                launch {
                    viewModel.paired.collect { paired ->
                        if (paired) pairPanel.visibility = View.GONE
                    }
                }
                launch {
                    viewModel.demoMode.collect { demo ->
                        demoModeButton.text = if (demo) getString(R.string.demo_stop) else getString(R.string.demo_start)
                        sendDemoFileButton.visibility = if (demo) View.VISIBLE else View.GONE
                    }
                }
            }
        }
    }
}
