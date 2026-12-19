package com.example.ptp.ui.social

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.social.data.Conversation
import com.example.ptp.ui.common.StateOverlay
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

/** 会话列表：群聊与各私聊入口 */
class ConversationListActivity : AppCompatActivity(R.layout.activity_conversations) {

    private val container by lazy { (application as MyApp).container }
    private val viewModel: SocialViewModel by viewModels {
        viewModelFactory { SocialViewModel(container) }
    }

    private val adapter = ConversationAdapter { openChat(it) }
    private lateinit var overlay: StateOverlay
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        overlay = findViewById(R.id.stateOverlay)
        statusView = findViewById(R.id.socialStatus)
        val list = findViewById<RecyclerView>(R.id.conversationList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.newChat).setOnClickListener {
            startActivity(Intent(this, MemberPickerActivity::class.java))
        }
        findViewById<Button>(R.id.lanDirect).setOnClickListener { showLanDialog() }
        findViewById<Button>(R.id.demoMode).setOnClickListener {
            viewModel.startDemo()
            Toast.makeText(this, "演示模式已开启：发消息会自动收到回复", Toast.LENGTH_SHORT).show()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.connected.collect { renderStatus() } }
                launch { viewModel.role.collect { renderStatus() } }
                launch { viewModel.members.collect { renderStatus() } }
                launch {
                    viewModel.messages.collect {
                        val conversations = viewModel.conversations()
                        adapter.submitList(conversations)
                        if (conversations.isEmpty()) {
                            overlay.showEmpty("还没有会话，点「发起聊天」开始", null, null)
                        } else {
                            overlay.hide()
                        }
                    }
                }
            }
        }
    }

    private fun renderStatus() {
        statusView.text = if (viewModel.connected.value) {
            "已连接 · ${viewModel.role.value} · ${viewModel.members.value.size} 人在线"
        } else {
            "未连接：请先回到首页搜索并连接设备"
        }
    }

    /** 局域网直连：绕过 Wi-Fi Direct，直接用局域网 IP 建立聊天（用于模拟器/真机同网段演示） */
    private fun showLanDialog() {
        val input = EditText(this).apply {
            hint = "对方 IP（留空自动扫描）"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("局域网直连（本机 ${localIp()}）")
            .setMessage("一台设备选「本机作为群主」，另一台选「连接群主」并填群主 IP。")
            .setView(input)
            .setPositiveButton("本机作为群主") { _, _ ->
                viewModel.startAsHost()
                Toast.makeText(this, "已作为群主启动，等待对方连接", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("连接群主") { _, _ ->
                viewModel.startAsClient(input.text.toString().trim())
                Toast.makeText(this, "正在连接群主…", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun localIp(): String {
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .forEach { nif ->
                    nif.inetAddresses.asSequence()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress }
                        .forEach { return it.hostAddress }
                }
        }
        return "未知"
    }

    private fun openChat(conversation: Conversation) {
        startActivity(
            Intent(this, ChatActivity::class.java).apply {
                putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.id)
                putExtra(ChatActivity.EXTRA_CONVERSATION_NAME, conversation.name)
            }
        )
    }
}
