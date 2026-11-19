package com.example.ptp.net

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.ptp.HomeActivity
import com.example.ptp.MyApp
import com.example.ptp.R
import com.example.ptp.domain.TransferPlanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 传输期间的前台服务：把传输放到前台，保证 App 切后台/锁屏时不被系统回收，
 * 同时用通知展示进度。
 */
class TransferService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastNotification: Notification? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat(buildNotification(null, null))
        scope.launch {
            val controller = MyApp.instance.container.controller
            combine(controller.connection, controller.active) { conn, active -> conn to active }
                .collect { (conn, active) ->
                    val notification = buildNotification(conn, active)
                    lastNotification = notification
                    runCatching {
                        getSystemService(NotificationManager::class.java)
                            ?.notify(NOTIFICATION_ID, notification)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        connection: ConnectionState?,
        active: ActiveTransfer?
    ): Notification {
        val intent = Intent(this, HomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val text: String
        var progress = -1
        var indeterminate = false

        if (active != null) {
            val verb = if (active.receiving) "接收" else "发送"
            title = "$verb ${active.name}"
            text = "${TransferPlanner.humanSize(active.transferred)} / ${TransferPlanner.humanSize(active.total)}"
            progress = active.percent
        } else {
            title = "pTp 传输服务"
            text = when (connection) {
                is ConnectionState.Connected ->
                    if (connection.isGroupOwner) "组主模式，等待对方连接" else "已连接 ${connection.peerName}"
                is ConnectionState.Connecting -> "正在连接 ${connection.peerName}"
                is ConnectionState.Scanning -> "正在搜索设备"
                else -> "等待连接…"
            }
            indeterminate = true
        }

        return NotificationCompat.Builder(this, MyApp.TRANSFER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .setProgress(100, progress.coerceAtLeast(0), indeterminate)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 1001
    }
}
