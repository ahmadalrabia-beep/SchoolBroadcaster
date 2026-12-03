package com.school.broadcaster

import java.io.ByteArrayOutputStream

object TsMuxer {
    private var patCc = 0
    private var pmtCc = 0
    private var vidCc = 0
    private var audCc = 0
    private var pktCount = 0

    private val patBytes = byteArrayOf(
        0x47, 0x40, 0x00, 0x10, 0x00, 0x00, 0xB0.toByte(), 0x0D, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
        0x00, 0x01, 0xE1.toByte(), 0x00, 0x2A, 0xB1.toByte(), 0x04, 0xB2.toByte()
    )

    private val pmtBytes = byteArrayOf(
        0x47, 0x41, 0x00, 0x10, 0x00, 0x02, 0xB0.toByte(), 0x17, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
        0xE1.toByte(), 0x01, 0xF0.toByte(), 0x00,
        0x1B, 0xE1.toByte(), 0x01, 0xF0.toByte(), 0x00, // H.264 PID 0x101
        0x0F, 0xE1.toByte(), 0x02, 0xF0.toByte(), 0x00, // AAC PID 0x102
        0x2F, 0x44, 0xB9.toByte(), 0x9B.toByte()
    )

    fun wrapVideo(h264: ByteArray, pts: Long): ByteArray = muxPes(0x101, 0xE0, h264, pts, true)
    fun wrapAudio(aac: ByteArray, pts: Long): ByteArray = muxPes(0x102, 0xC0, aac, pts, false)

    private fun muxPes(pid: Int, streamId: Int, data: ByteArray, pts: Long, isVideo: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        if (isVideo && (pktCount++ % 15 == 0)) {
            out.write(pad188(patBytes, patCc++))
            out.write(pad188(pmtBytes, pmtCc++))
        }
        val pesHeader = ByteArray(14)
        pesHeader[0] = 0x00; pesHeader[1] = 0x00; pesHeader[2] = 0x01; pesHeader[3] = streamId.toByte()
        val pesLen = if (isVideo) 0 else (data.size + 8)
        pesHeader[4] = ((pesLen shr 8) and 0xFF).toByte(); pesHeader[5] = (pesLen and 0xFF).toByte()
        pesHeader[6] = 0x80.toByte(); pesHeader[7] = 0x80.toByte(); pesHeader[8] = 0x05
        pesHeader[9] = (((pts shr 30) and 0x07) shl 1 or 0x21).toByte()
        pesHeader[10] = ((pts shr 22) and 0xFF).toByte()
        pesHeader[11] = (((pts shr 15) and 0x7F) shl 1 or 0x01).toByte()
        pesHeader[12] = ((pts shr 7) and 0xFF).toByte()
        pesHeader[13] = (((pts and 0x7F) shl 1) or 0x01).toByte()

        val payload = pesHeader + data
        var offset = 0
        var first = true
        while (offset < payload.size) {
            val pkt = ByteArray(188) { 0xFF.toByte() }
            pkt[0] = 0x47
            pkt[1] = (((if (first) 0x40 else 0x00) or ((pid shr 8) and 0x1F))).toByte()
            pkt[2] = (pid and 0xFF).toByte()
            val cc = if (isVideo) (vidCc++ and 0x0F) else (audCc++ and 0x0F)
            val rem = payload.size - offset
            if (rem >= 184) {
                pkt[3] = (0x10 or cc).toByte()
                System.arraycopy(payload, offset, pkt, 4, 184)
                offset += 184
            } else {
                val stuff = 184 - rem
                pkt[3] = (0x30 or cc).toByte()
                pkt[4] = (stuff - 1).toByte()
                if (stuff > 1) pkt[5] = 0x00
                System.arraycopy(payload, offset, pkt, 4 + stuff, rem)
                offset += rem
            }
            out.write(pkt)
            first = false
        }
        return out.toByteArray()
    }

    private fun pad188(src: ByteArray, cc: Int): ByteArray {
        val pkt = ByteArray(188) { 0xFF.toByte() }
        System.arraycopy(src, 0, pkt, 0, src.size)
        pkt[3] = (0x10 or (cc and 0x0F)).toByte()
        return pkt
    }
}
