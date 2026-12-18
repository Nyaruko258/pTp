package com.example.ptp.social.audio

import android.media.MediaRecorder
import java.io.File

/**
 * 语音录制封装：输出 AAC/M4A 文件，最长 60 秒。
 * 不持有 Activity，避免生命周期泄漏；调用方负责权限与生命周期。
 */
class VoiceRecorder {

    private var recorder: MediaRecorder? = null
    private var output: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    @Suppress("DEPRECATION")
    fun start(file: File): Boolean {
        if (recorder != null) return false
        return runCatching {
            file.parentFile?.mkdirs()
            MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }.also { recorder = it }
            output = file
            startedAt = System.currentTimeMillis()
            true
        }.getOrElse {
            runCatching { recorder?.release() }
            recorder = null
            false
        }
    }

    /** 停止录制，返回 (音频文件, 时长毫秒) */
    @Suppress("DEPRECATION")
    fun stop(): Pair<File, Long>? {
        val r = recorder ?: return null
        val duration = (System.currentTimeMillis() - startedAt).coerceAtMost(MAX_DURATION_MS)
        runCatching {
            r.stop()
            r.release()
        }
        recorder = null
        val file = output ?: return null
        output = null
        return file to duration
    }

    @Suppress("DEPRECATION")
    fun cancel() {
        runCatching { recorder?.reset(); recorder?.release() }
        recorder = null
        output?.delete()
        output = null
    }

    companion object {
        const val MAX_DURATION_MS = 60_000L
    }
}
