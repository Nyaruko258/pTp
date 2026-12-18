package com.example.ptp.ui.social

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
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

    private fun openChat(conversation: Conversation) {
        startActivity(
            Intent(this, ChatActivity::class.java).apply {
                putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.id)
                putExtra(ChatActivity.EXTRA_CONVERSATION_NAME, conversation.name)
            }
        )
    }
}
