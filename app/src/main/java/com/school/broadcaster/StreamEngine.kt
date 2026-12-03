package com.school.broadcaster

import android.annotation.SuppressLint
import android.media.*
import android.view.Surface
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class StreamEngine(private val serverUrl: String, private val onStatus: (String) -> Unit) {
    @Volatile var isStreaming = false
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var outStream: OutputStream? = null
    private var conn: HttpURLConnection? = null
    var inputSurface: Surface? = null
        private set

    fun getOrCreateSurface(width: Int = 1280, height: Int = 720): Surface? {
        if (inputSurface != null) return inputSurface
        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = videoCodec!!.createInputSurface()
            inputSurface
        } catch (e: Exception) {
            onStatus("⚠ خطأ مشفر الفيديو: ${e.message}")
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isStreaming || videoCodec == null) return
        isStreaming = true
        thread {
            try {
                conn = (URL("$serverUrl/push_stream?reset=1").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setChunkedStreamingMode(8192)
                    connectTimeout = 4000
                }
                outStream = conn!!.outputStream
                onStatus("● البث المباشر نشط الآن (صوت نقي وصورة HD)")

                videoCodec?.start()
                startAudio()

                val bufInfo = MediaCodec.BufferInfo()
                var ptsCounter = 0L
                while (isStreaming) {
                    val idx = videoCodec?.dequeueOutputBuffer(bufInfo, 10000) ?: -1
                    if (idx >= 0) {
                        val encoded = videoCodec!!.getOutputBuffer(idx)
                        if (encoded != null && bufInfo.size > 0) {
                            val raw = ByteArray(bufInfo.size)
                            encoded.position(bufInfo.offset)
                            encoded.get(raw)
                            ptsCounter += 3000
                            val tsPackets = TsMuxer.wrapVideo(raw, ptsCounter)
                            synchronized(this) {
                                outStream?.write(tsPackets)
                                outStream?.flush()
                            }
                        }
                        videoCodec?.releaseOutputBuffer(idx, false)
                    }
                }
            } catch (_: Exception) {
                onStatus("⚠ توقف الاتصال بالسيرفر")
            } finally {
                stopInternal()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudio() {
        try {
            val sampleRate = 44100
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) return
            audioRecord = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
            val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
            }
            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            audioRecord?.startRecording()

            thread {
                val pcmBuf = ByteArray(2048)
                val info = MediaCodec.BufferInfo()
                var audioPts = 0L
                while (isStreaming) {
                    try {
                        val read = audioRecord?.read(pcmBuf, 0, pcmBuf.size) ?: 0
                        if (read > 0) {
                            // تضخيم الصوت رقمياً (Gain 2.5x) ليكون واضحاً وقوياً في الفصول
                            for (i in 0 until read - 1 step 2) {
                                val sample = ((pcmBuf[i + 1].toInt() shl 8) or (pcmBuf[i].toInt() and 0xFF)).toShort()
                                val boosted = (sample * 2.5).toInt().coerceIn(-32768, 32767)
                                pcmBuf[i] = (boosted and 0xFF).toByte()
                                pcmBuf[i + 1] = ((boosted shr 8) and 0xFF).toByte()
                            }
                            val inIdx = audioCodec?.dequeueInputBuffer(5000) ?: -1
                            if (inIdx >= 0) {
                                val inBuf = audioCodec!!.getInputBuffer(inIdx)!!
                                inBuf.clear(); inBuf.put(pcmBuf, 0, read)
                                audioCodec?.queueInputBuffer(inIdx, 0, read, System.nanoTime() / 1000, 0)
                            }
                        }
                        var outIdx = audioCodec?.dequeueOutputBuffer(info, 0) ?: -1
                        while (outIdx >= 0) {
                            val outBuf = audioCodec!!.getOutputBuffer(outIdx)!!
                            if (info.size > 0) {
                                val adts = ByteArray(info.size + 7)
                                addAdtsHeader(adts, adts.size)
                                outBuf.position(info.offset); outBuf.get(adts, 7, info.size)
                                audioPts += 2090
                                val tsAudio = TsMuxer.wrapAudio(adts, audioPts)
                                synchronized(this) { outStream?.write(tsAudio) }
                            }
                            audioCodec?.releaseOutputBuffer(outIdx, false)
                            outIdx = audioCodec?.dequeueOutputBuffer(info, 0) ?: -1
                        }
                    } catch (_: Exception) { break }
                }
            }
        } catch (_: Exception) {}
    }

    private fun addAdtsHeader(packet: ByteArray, len: Int) {
        packet[0] = 0xFF.toByte(); packet[1] = 0xF9.toByte()
        packet[2] = ((1 shl 6) + (4 shl 2) + 0).toByte()
        packet[3] = ((1 shl 6) + (len shr 11)).toByte()
        packet[4] = ((len and 0x7FF) shr 3).toByte()
        packet[5] = (((len and 7) shl 5) + 0x1F).toByte()
        packet[6] = 0xFC.toByte()
    }

    fun stop() { isStreaming = false }

    private fun stopInternal() {
        try { audioRecord?.stop(); audioRecord?.release() } catch (_: Exception) {}
        try { audioCodec?.stop(); audioCodec?.release() } catch (_: Exception) {}
        try { videoCodec?.stop(); videoCodec?.release() } catch (_: Exception) {}
        try { inputSurface?.release(); inputSurface = null } catch (_: Exception) {}
        try { outStream?.close(); conn?.disconnect() } catch (_: Exception) {}
    }

    companion object {
        fun findServerIP(onFound: (String) -> Unit) {
            thread {
                try {
                    var myIp = ""
                    for (intf in NetworkInterface.getNetworkInterfaces()) {
                        for (addr in intf.inetAddresses) {
                            if (!addr.isLoopbackAddress && addr is Inet4Address) myIp = addr.hostAddress ?: ""
                        }
                    }
                    if (!myIp.contains(".")) return@thread
                    val prefix = myIp.substringBeforeLast(".") + "."
                    val pool = Executors.newFixedThreadPool(35)
                    for (i in 1..254) {
                        val ip = prefix + i
                        pool.execute {
                            try {
                                val c = URL("http://$ip/hello").openConnection() as HttpURLConnection
                                c.connectTimeout = 600; c.readTimeout = 600
                                if (c.inputStream.bufferedReader().readText().startsWith("SCHOOL_SERVER_OK")) onFound(ip)
                            } catch (_: Exception) {}
                        }
                    }
                    pool.shutdown()
                } catch (_: Exception) {}
            }
        }
    }
}
