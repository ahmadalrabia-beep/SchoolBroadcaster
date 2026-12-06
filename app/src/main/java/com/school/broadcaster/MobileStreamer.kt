package com.school.broadcaster

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object MobileStreamer {
    @Volatile var isStreaming = false
    private var recorder: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun startRadio(serverIp: String, target: String, sender: String, onState: (Boolean) -> Unit) {
        if (isStreaming) return
        isStreaming = true
        onState(true)

        thread {
            var conn: HttpURLConnection? = null
            try {
                val rate = 16000
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                recorder = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
                recorder?.startRecording()

                conn = URL("http://$serverIp:8090/push_stream?reset=1").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setChunkedStreamingMode(4096)
                val out = conn.outputStream

                AdminNetwork.sendCommand(serverIp, target, "live", "http://$serverIp:8090/live_stream#radio", 0, 0, "🎙 إذاعة حية — $sender")

                val pcm = ByteArray(4096)
                out.write(buildWavHeader(rate))
                while (isStreaming) {
                    val read = recorder?.read(pcm, 0, pcm.size) ?: 0
                    if (read > 0) {
                        out.write(pcm, 0, read)
                        out.flush()
                    }
                }
                out.close()
            } catch (_: Exception) {
            } finally {
                stopRadio(serverIp, target, sender, onState)
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }

    fun stopRadio(serverIp: String, target: String, sender: String, onState: (Boolean) -> Unit) {
        if (!isStreaming) return
        isStreaming = false
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        recorder = null
        onState(false)
        thread { AdminNetwork.sendCommand(serverIp, target, "idle", "", 0, 0, sender) }
    }

    private fun buildWavHeader(rate: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val byteRate = rate * 2
        out.write("RIFF".toByteArray())
        out.write(intToBytes(0x7FFFFFFF))
        out.write("WAVEfmt ".toByteArray())
        out.write(intToBytes(16))
        out.write(shortToBytes(1))
        out.write(shortToBytes(1))
        out.write(intToBytes(rate))
        out.write(intToBytes(byteRate))
        out.write(shortToBytes(2))
        out.write(shortToBytes(16))
        out.write("data".toByteArray())
        out.write(intToBytes(0x7FFFFFFF))
        return out.toByteArray()
    }

    private fun intToBytes(v: Int) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte(), ((v shr 16) and 0xff).toByte(), ((v shr 24) and 0xff).toByte())
    private fun shortToBytes(v: Int) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte())
}
