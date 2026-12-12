package com.example.ptp.social.audio

import android.media.MediaPlayer
import java.io.File

/** 语音播放封装：一次只播一条，切换时释放上一条 */
class VoicePlayer {

    private var player: MediaPlayer? = null
    var playingPath: String? = null
        private set

    val isPlaying: Boolean get() = player?.isPlaying == true

    fun play(file: File, onComplete: () -> Unit = {}): Boolean {
        stop()
        return runCatching {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { onComplete(); stop() }
                prepare()
                start()
            }
            playingPath = file.absolutePath
        }.isSuccess
    }

    fun stop() {
        runCatching { player?.reset(); player?.release() }
        player = null
        playingPath = null
    }

    fun release() = stop()
}
