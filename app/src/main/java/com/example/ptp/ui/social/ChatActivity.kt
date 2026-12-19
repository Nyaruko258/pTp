package com.example.ptp.ui.social

import android.Manifest
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.helper.PermissionHelper
import com.example.ptp.social.audio.VoiceFiles
import com.example.ptp.social.audio.VoicePlayer
import com.example.ptp.social.audio.VoiceRecorder
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch
import java.io.File

/** 聊天室：文本消息 + 语音消息收发 */
class ChatActivity : AppCompatActivity(R.layout.activity_chat) {

    private val container by lazy { (application as MyApp).container }
    private val viewModel: SocialViewModel by viewModels {
        viewModelFactory { SocialViewModel(container) }
    }

    private val permissionHelper = PermissionHelper(this)
    private val recorder = VoiceRecorder()
    private var player: VoicePlayer? = null

    private lateinit var conversationId: String
    private lateinit var adapter: ChatAdapter
    private lateinit var input: EditText
    private lateinit var voiceButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID) ?: run {
            finish(); return
        }
        val conversationName = intent.getStringExtra(EXTRA_CONVERSATION_NAME).orEmpty()
        findViewById<TextView>(R.id.chatTitle).text = conversationName

        input = findViewById(R.id.chatInput)
        voiceButton = findViewById(R.id.voiceButton)
        adapter = ChatAdapter { path -> playVoice(path) }
        val list = findViewById<RecyclerView>(R.id.messageList)
        val layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.layoutManager = layoutManager
        list.adapter = adapter

        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.sendText).setOnClickListener {
            val text = input.text.toString()
            if (text.isBlank()) return@setOnClickListener
            viewModel.sendText(conversationId, text)
            input.setText("")
        }
        // 软键盘「发送」键（IME action）同样触发发送，方便回车快捷发送
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                val text = input.text.toString()
                if (text.isNotBlank()) {
                    viewModel.sendText(conversationId, text)
                    input.setText("")
                }
                true
            } else {
                false
            }
        }
        voiceButton.setOnClickListener { toggleRecord() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.messages.collect {
                    val history = viewModel.history(conversationId)
                    adapter.submitList(history) {
                        if (history.isNotEmpty()) list.scrollToPosition(history.size - 1)
                    }
                }
            }
        }
    }

    private fun toggleRecord() {
        if (recorder.isRecording) {
            val result = recorder.stop()
            voiceButton.text = getString(R.string.social_voice)
            if (result == null) return
            val (file, duration) = result
            val audio = file.readBytes()
            if (!VoiceFiles.isValid(audio)) {
                Toast.makeText(this, "语音过长或为空", Toast.LENGTH_SHORT).show()
                file.delete()
                return
            }
            viewModel.sendVoice(conversationId, audio, duration)
            // 临时录音文件已由 ChatController 落盘为消息附件，删除原始文件避免残留
            file.delete()
        } else {
            permissionHelper.requestRecordAudio { granted ->
                if (!granted) {
                    Toast.makeText(this, "需要麦克风权限才能发送语音", Toast.LENGTH_SHORT).show()
                    return@requestRecordAudio
                }
                val file = VoiceFiles.voiceFile(viewModel.voiceDir(), System.currentTimeMillis().toString())
                if (recorder.start(file)) {
                    voiceButton.text = getString(R.string.social_voice_stop)
                    Toast.makeText(this, "正在录音，再次点击发送", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "无法启动录音", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun playVoice(path: String) {
        if (path.isBlank()) {
            Toast.makeText(this, "语音文件已丢失", Toast.LENGTH_SHORT).show()
            return
        }
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(this, "语音文件不存在", Toast.LENGTH_SHORT).show()
            return
        }
        val p = player ?: VoicePlayer().also { player = it }
        val ok = p.play(file)
        if (!ok) Toast.makeText(this, "语音播放失败", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        recorder.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_CONVERSATION_NAME = "extra_conversation_name"
    }
}
