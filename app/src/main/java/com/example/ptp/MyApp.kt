package com.example.ptp

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class MyApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        container = AppContainer(this)
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            TRANSFER_CHANNEL_ID,
            "文件传输",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "显示 pTp 传输进度" }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val TRANSFER_CHANNEL_ID = "ptp_transfer"

        lateinit var instance: MyApp
            private set
    }
}
