package com.example.ptp.ui.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ptp.HomeActivity
import com.example.ptp.MyApp
import com.example.ptp.net.ConnectionState
import kotlinx.coroutines.launch

/**
 * 分享扩展入口：从相册 / 文件管理器 / 其他 App「分享」文本或文件到 pTp，直达传输。
 *
 * 已连接时直接发送；未连接时引导用户先回首页连接设备。
 */
class ShareReceiverActivity : AppCompatActivity() {

    private val container by lazy { (application as MyApp).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent) {
        val controller = container.controller
        val connected = controller.connection.value is ConnectionState.Connected

        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val uris = extractStreams(intent)

        when {
            !connected -> {
                Toast.makeText(this, "请先在 pTp 中连接设备，再分享", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(this, HomeActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
                finish()
            }

            !text.isNullOrBlank() -> {
                lifecycleScope.launch {
                    controller.sendText(text)
                    finish()
                }
            }

            uris.isNotEmpty() -> {
                lifecycleScope.launch {
                    var ok = 0
                    uris.forEach { uri -> if (controller.sendFile(uri)) ok++ }
                    Toast.makeText(
                        this@ShareReceiverActivity,
                        "发送完成：成功 $ok / ${uris.size}",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
            }

            else -> {
                Toast.makeText(this, "没有可分享的内容", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun extractStreams(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND_MULTIPLE ->
            intent.getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)
                ?.filterIsInstance<Uri>()
                ?: emptyList()

        Intent.ACTION_SEND ->
            (intent.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri)
                ?.let { listOf(it) }
                ?: emptyList()

        else -> emptyList()
    }
}
