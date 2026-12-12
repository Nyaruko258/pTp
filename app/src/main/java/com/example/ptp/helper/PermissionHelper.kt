package com.example.ptp.helper

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * 权限申请封装：用 Activity Result API 在构造期注册（避免 RESUMED 时注册崩溃）。
 * 拒绝后不会阻塞业务，调用方可以给出相应的引导与替代方案。
 */
class PermissionHelper(private val activity: AppCompatActivity) {

    private var pending: ((Boolean) -> Unit)? = null

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val callback = pending
        pending = null
        callback?.invoke(granted)
    }

    fun isGranted(permission: String): Boolean = ContextCompat.checkSelfPermission(
        activity, permission
    ) == PackageManager.PERMISSION_GRANTED

    fun request(permission: String, onResult: (Boolean) -> Unit) {
        if (isGranted(permission)) {
            onResult(true)
            return
        }
        pending = onResult
        launcher.launch(permission)
    }

    fun requestNearbyDevices(onResult: (Boolean) -> Unit) =
        request(Manifest.permission.NEARBY_WIFI_DEVICES, onResult)

    fun requestNotificationsIfNeeded(onResult: (Boolean) -> Unit = {}) =
        request(Manifest.permission.POST_NOTIFICATIONS, onResult)

    fun requestRecordAudio(onResult: (Boolean) -> Unit) =
        request(Manifest.permission.RECORD_AUDIO, onResult)

    /** 用户勾选了“不再询问”时，去系统设置里开权限 */
    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", activity.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activity.startActivity(intent) }
    }
}
