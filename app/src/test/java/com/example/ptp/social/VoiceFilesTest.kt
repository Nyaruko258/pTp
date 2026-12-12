package com.example.ptp.social

import com.example.ptp.social.audio.VoiceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoiceFilesTest {

    @Test
    fun formatsDuration() {
        assertEquals("00:03", VoiceFiles.formatDuration(3600))
        assertEquals("01:05", VoiceFiles.formatDuration(65_000))
        assertEquals("00:00", VoiceFiles.formatDuration(0))
    }

    @Test
    fun validatesAudioSize() {
        assertFalse(VoiceFiles.isValid(ByteArray(0)))
        assertTrue(VoiceFiles.isValid(ByteArray(1024)))
        assertFalse(VoiceFiles.isValid(ByteArray(VoiceFiles.MAX_BYTES + 1)))
    }

    @Test
    fun buildsVoiceFilePath() {
        val file = VoiceFiles.voiceFile(File("/tmp/voice"), "msg-1")
        assertEquals("voice_msg-1.m4a", file.name)
        assertEquals("voice", file.parentFile.name)
    }
}
