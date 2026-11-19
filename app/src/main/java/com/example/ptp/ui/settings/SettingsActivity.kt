package com.example.ptp.ui.settings

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.ui.common.viewModelFactory
import kotlinx.coroutines.launch

/**
 * 设置页：设备名、自动接收、演示模式、接收目录、清空历史。
 */
class SettingsActivity : AppCompatActivity(R.layout.activity_settings) {

    private val container by lazy { (application as MyApp).container }

    private val viewModel: SettingsViewModel by viewModels {
        viewModelFactory { SettingsViewModel(container) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val nameInput = findViewById<EditText>(R.id.deviceNameInput)
        val autoAccept = findViewById<Switch>(R.id.autoAcceptSwitch)
        val demoMode = findViewById<Switch>(R.id.demoModeSwitch)

        findViewById<TextView>(R.id.receivedDir).text = "接收目录：${viewModel.receivedDirPath}"
        nameInput.setText(viewModel.settings.value.deviceName)

        findViewById<Button>(R.id.back).setOnClickListener { finish() }

        findViewById<Button>(R.id.saveName).setOnClickListener {
            viewModel.saveDeviceName(nameInput.text.toString())
            Toast.makeText(this, "已保存设备名", Toast.LENGTH_SHORT).show()
        }

        autoAccept.setOnCheckedChangeListener { _, checked ->
            if (autoAccept.isChecked != viewModel.settings.value.autoAccept) {
                viewModel.setAutoAccept(checked)
            }
        }

        demoMode.setOnCheckedChangeListener { _, checked ->
            if (demoMode.isChecked != viewModel.settings.value.demoMode) {
                viewModel.setDemoMode(checked)
                Toast.makeText(
                    this,
                    if (checked) "演示模式已开启（本机回环）" else "演示模式已关闭",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        findViewById<Button>(R.id.clearHistory).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("清空历史")
                .setMessage("确定删除所有传输记录吗？")
                .setPositiveButton("删除") { _, _ ->
                    viewModel.clearHistory()
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("取消", null)
                .show()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.settings.collect { settings ->
                    if (!nameInput.hasFocus()) nameInput.setText(settings.deviceName)
                    if (autoAccept.isChecked != settings.autoAccept) autoAccept.isChecked = settings.autoAccept
                    if (demoMode.isChecked != settings.demoMode) demoMode.isChecked = settings.demoMode
                }
            }
        }
    }
}
