package com.example.ptp

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.composition.PeerAdapter
import com.example.ptp.helper.PermissionHelper
import com.example.ptp.`object`.P2pReceiver
import com.example.ptp.net.ConnectionState
import com.example.ptp.ui.common.StateOverlay
import com.example.ptp.ui.common.viewModelFactory
import com.example.ptp.ui.history.HistoryActivity
import com.example.ptp.ui.home.HomeViewModel
import com.example.ptp.ui.settings.SettingsActivity
import com.example.ptp.ui.transfer.TransferActivity
import kotlinx.coroutines.launch

/**
 * 首页：设备发现列表（按推荐分排序）→ 连接 → 进入传输面板。
 * 列表支持 加载中 / 空 / 错误 三种状态。
 */
class HomeActivity : AppCompatActivity(R.layout.activity_home) {

    private val container by lazy { (application as MyApp).container }

    private val viewModel: HomeViewModel by viewModels {
        viewModelFactory { HomeViewModel(container) }
    }

    private val permissionHelper = PermissionHelper(this)

    private val peerAdapter = PeerAdapter(
        onConnect = { peer -> viewModel.connect(peer) },
        onToggleFavorite = { peer -> viewModel.toggleFavorite(peer) }
    )

    private lateinit var statusView: TextView
    private lateinit var overlay: StateOverlay
    private lateinit var banner: View
    private lateinit var disconnectButton: Button
    private var p2pReceiver: P2pReceiver? = null
    private var pairDialogShowing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        statusView = findViewById(R.id.connectionStatus)
        overlay = findViewById(R.id.stateOverlay)
        banner = findViewById(R.id.permissionBanner)
        disconnectButton = findViewById(R.id.disconnect)

        findViewById<TextView>(R.id.deviceName).text =
            getString(R.string.device_name, container.settingsStore.settings.value.deviceName)

        val list = findViewById<RecyclerView>(R.id.peerList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = peerAdapter
        list.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))

        findViewById<Button>(R.id.scan).setOnClickListener { startScan() }
        findViewById<Button>(R.id.openTransfer).setOnClickListener {
            startActivity(Intent(this, TransferActivity::class.java))
        }
        disconnectButton.setOnClickListener { viewModel.disconnect() }
        findViewById<Button>(R.id.openSocial).setOnClickListener {
            startActivity(Intent(this, com.example.ptp.ui.social.ConversationListActivity::class.java))
        }
        findViewById<Button>(R.id.openDashboard).setOnClickListener {
            startActivity(Intent(this, com.example.ptp.ui.dashboard.DashboardActivity::class.java))
        }
        findViewById<Button>(R.id.openHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<Button>(R.id.openSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.grantPermission).setOnClickListener {
            permissionHelper.requestNearbyDevices { granted ->
                updatePermissionBanner()
                if (granted) viewModel.scan()
                else Toast.makeText(this, "需要「附近设备」权限才能搜索设备，请到系统设置中开启", Toast.LENGTH_LONG).show()
            }
        }

        // 权限被永久拒绝时，长按提示条可直达系统设置
        banner.setOnLongClickListener {
            permissionHelper.openAppSettings()
            true
        }

        setupReceiver()
        observe()

        if (!container.p2pHelper.isSupported()) {
            overlay.showError("本机不支持 Wi-Fi Direct，无法使用局域网互传", null, null)
        }
    }

    private fun setupReceiver() {
        val helper = container.p2pHelper
        val manager = helper.manager
        val channel = helper.channel
        if (manager != null && channel != null) {
            p2pReceiver = P2pReceiver(manager, channel)
        }
    }

    private fun observe() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.ranked.collect { ranked ->
                        peerAdapter.submitList(ranked)
                        if (ranked.isEmpty()) {
                            val state = viewModel.connection.value
                            if (state is ConnectionState.Scanning) {
                                overlay.showLoading(getString(R.string.searching))
                            } else {
                                overlay.showEmpty(getString(R.string.empty_peers), getString(R.string.scan_devices)) { startScan() }
                            }
                        } else {
                            overlay.hide()
                        }
                    }
                }
                launch {
                    viewModel.connection.collect { state ->
                        statusView.text = when (state) {
                            is ConnectionState.Idle -> "未连接"
                            is ConnectionState.Scanning -> "正在搜索…"
                            is ConnectionState.Connecting -> "正在连接 ${state.peerName}…"
                            is ConnectionState.Connected ->
                                "已连接 ${state.peerName}（${if (state.isGroupOwner) "组主" else "组员"}）"
                            is ConnectionState.Failed -> "连接失败：${state.message}"
                        }
                        disconnectButton.visibility =
                            if (state is ConnectionState.Connected) View.VISIBLE else View.GONE
                    }
                }
                launch {
                    viewModel.settings.collect { settings ->
                        findViewById<TextView>(R.id.deviceName).text =
                            getString(R.string.device_name, settings.deviceName)
                    }
                }
                launch {
                    viewModel.pairCode.collect { code ->
                        if (code == null) {
                            pairDialogShowing = false
                        } else if (viewModel.connection.value is ConnectionState.Connected && !pairDialogShowing) {
                            pairDialogShowing = true
                            showPairDialog(code)
                        }
                    }
                }
            }
        }
    }

    private fun showPairDialog(code: String) {
        AlertDialog.Builder(this)
            .setTitle("核对配对码")
            .setMessage("请确认两台设备显示相同的 6 位配对码：\n\n$code\n\n一致则点「确认」，不一致请断开重连。")
            .setPositiveButton("确认") { _, _ -> viewModel.confirmPairing() }
            .setNegativeButton("取消") { _, _ -> viewModel.disconnect() }
            .setCancelable(false)
            .show()
    }

    private fun startScan() {
        if (!permissionHelper.isGranted(Manifest.permission.NEARBY_WIFI_DEVICES)) {
            banner.visibility = View.VISIBLE
            permissionHelper.requestNearbyDevices { granted ->
                updatePermissionBanner()
                if (granted) {
                    viewModel.scan()
                } else {
                    overlay.showEmpty("没有「附近设备」权限，无法搜索设备", "去授权") {
                        permissionHelper.openAppSettings()
                    }
                }
            }
            return
        }
        banner.visibility = View.GONE
        overlay.showLoading(getString(R.string.searching))
        viewModel.scan()
    }

    private fun updatePermissionBanner() {
        banner.visibility =
            if (permissionHelper.isGranted(Manifest.permission.NEARBY_WIFI_DEVICES)) View.GONE
            else View.VISIBLE
    }

    override fun onStart() {
        super.onStart()
        p2pReceiver?.let { registerReceiver(it, it.intentFilter, RECEIVER_EXPORTED) }
        viewModel.refreshPermissionIndependentState()
    }

    override fun onStop() {
        p2pReceiver?.let { unregisterReceiver(it) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
    }
}
