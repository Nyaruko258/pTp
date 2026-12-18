package com.example.ptp.ui.social

import android.content.Intent
import android.os.Bundle
import android.widget.Button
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
import com.example.ptp.social.data.Member
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch

/** 选择接收对象：点击成员进入私聊，或选择群聊广播 */
class MemberPickerActivity : AppCompatActivity(R.layout.activity_member_picker) {

    private val container by lazy { (application as MyApp).container }
    private val viewModel: SocialViewModel by viewModels {
        viewModelFactory { SocialViewModel(container) }
    }

    private val adapter = MemberAdapter { openPrivate(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val list = findViewById<RecyclerView>(R.id.memberList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.groupChat).setOnClickListener {
            openChat(Conversation.GROUP_ID, Conversation.GROUP_NAME)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 同时订阅成员与消息，保证成员表刷新时列表及时更新
                launch { viewModel.members.collect { adapter.submitList(viewModel.others()) } }
                launch { viewModel.messages.collect { adapter.submitList(viewModel.others()) } }
            }
        }
    }

    private fun openPrivate(member: Member) = openChat(member.id, member.name)

    private fun openChat(id: String, name: String) {
        startActivity(
            Intent(this, ChatActivity::class.java).apply {
                putExtra(ChatActivity.EXTRA_CONVERSATION_ID, id)
                putExtra(ChatActivity.EXTRA_CONVERSATION_NAME, name)
            }
        )
    }
}
