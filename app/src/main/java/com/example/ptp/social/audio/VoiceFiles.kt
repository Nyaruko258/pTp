package com.example.ptp.social.audio

import java.io.File

/** 语音文件的纯逻辑：命名、大小限制、时长展示（可 JVM 单测） */
object VoiceFiles {

    const val MAX_BYTES = 4 * 1024 * 1024

    fun fileName(messageId: String): String = "voice_$messageId.m4a"

    fun isValid(audio: ByteArray): Boolean =
        audio.isNotEmpty() && audio.size <= MAX_BYTES

    fun formatDuration(durationMs: Long): String {
        val seconds = (durationMs / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }

    fun voiceFile(dir: File, messageId: String): File = File(dir, fileName(messageId))
}
