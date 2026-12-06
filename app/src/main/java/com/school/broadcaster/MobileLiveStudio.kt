package com.school.broadcaster

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.Camera
import android.media.*
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

@Suppress("DEPRECATION")
object MobileLiveStudio {
    @Volatile private var isStreaming = false
    @Volatile private var latestJpeg: ByteArray? = null
    private var camera: Camera? = null
    private var camId = 0

    fun open(act: AppCompatActivity, serverIp: String, target: String, sender: String) {
        val perms = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (perms.any { ContextCompat.checkSelfPermission(act, it) != PackageManager.PERMISSION_GRANTED }) {
            ActivityCompat.requestPermissions(act, perms, 102)
            return
        }

        val handler = Handler(Looper.getMainLooper())
        val dlg = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(AdminUiHelper.SlateBg); layoutDirection = View.LAYOUT_DIRECTION_RTL }

        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(AdminUiHelper.DarkTeal); setPadding(28, 24, 28, 24)
        }
        top.addView(TextView(act).apply { text = "🎥 استوديو البث المباشر"; textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val btnFlip = AdminUiHelper.makeBtn(act, "🔄 قلب الكاميرا", AdminUiHelper.Emerald)
        val btnClose = AdminUiHelper.makeBtn(act, "✖ إغلاق", AdminUiHelper.RedAccent).apply { setOnClickListener { dlg.dismiss() } }
        top.addView(btnFlip); top.addView(View(act).apply { layoutParams = LinearLayout.LayoutParams(16, 1) }); top.addView(btnClose)
        root.addView(top)

        val surface = SurfaceView(act).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        root.addView(surface)

        val bottom = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE); setPadding(32, 24, 32, 32) }
        val pbMic = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; layoutParams = LinearLayout.LayoutParams(-1, 24).apply { setMargins(0, 8, 0, 16) } }
        val lblState = TextView(act).apply { text = "🟡 وضع المعاينة الآمنة — الكاميرا ظاهرة لك وحدك الآن"; textSize = 14f; setTextColor(Color.parseColor("#B45309")); typeface = Typeface.DEFAULT_BOLD }
        val btnGo = AdminUiHelper.makeBtn(act, "🔴 ابدأ البث المباشر للفصول الآن", AdminUiHelper.Emerald).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 18, 0, 0) } }

        bottom.addView(AdminUiHelper.makeLabel(act, "🎤 مؤشر صوت المايكروفون:"))
        bottom.addView(pbMic); bottom.addView(lblState); bottom.addView(btnGo)
        root.addView(bottom)

        fun startCam(holder: SurfaceHolder) {
            try {
                camera?.setPreviewCallback(null); camera?.stopPreview(); camera?.release()
                camera = Camera.open(camId)
                camera?.setDisplayOrientation(90)
                val p = camera?.parameters
                p?.setPreviewSize(640, 480)
                camera?.parameters = p
                camera?.setPreviewDisplay(holder)
                camera?.setPreviewCallback { data, cam ->
                    if (!isStreaming || data == null) return@setPreviewCallback
                    val sz = cam.parameters.previewSize
                    val yuv = YuvImage(data, ImageFormat.NV21, sz.width, sz.height, null)
                    val out = ByteArrayOutputStream()
                    yuv.compressToJpeg(Rect(0, 0, sz.width, sz.height), 65, out)
                    latestJpeg = out.toByteArray()
                }
                camera?.startPreview()
            } catch (_: Exception) {}
        }

        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { startCam(h) }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
            override fun surfaceDestroyed(h: SurfaceHolder) {}
        })

        btnFlip.setOnClickListener {
            if (Camera.getNumberOfCameras() > 1) { camId = if (camId == 0) 1 else 0; startCam(surface.holder) }
        }

        btnGo.setOnClickListener {
            if (isStreaming) {
                isStreaming = false
                lblState.text = "🟡 تم إيقاف البث — العودة لوضع المعاينة"
                lblState.setTextColor(Color.parseColor("#B45309"))
                btnGo.text = "🔴 ابدأ البث المباشر للفصول الآن"
                btnGo.background = AdminUiHelper.cardBg(AdminUiHelper.Emerald, 20f)
                thread { AdminNetwork.sendCommand(serverIp, target, "idle", "", 0, 0, sender) }
            } else {
                isStreaming = true
                lblState.text = "🔴 على الهواء مباشرة الآن — يتم البث للفصول!"
                lblState.setTextColor(AdminUiHelper.RedAccent)
                btnGo.text = "⏹ إيقاف البث المباشر وإعادة الشاشات للساعة"
                btnGo.background = AdminUiHelper.cardBg(AdminUiHelper.RedAccent, 20f)
                startStreamLoop(serverIp, target, sender)
            }
        }

        val micMonitor = startMicLevel { lvl -> handler.post { pbMic.progress = lvl } }
        dlg.setOnDismissListener {
            micMonitor.set(false)
            if (isStreaming) { isStreaming = false; thread { AdminNetwork.sendCommand(serverIp, target, "idle", "", 0, 0, sender) } }
            try { camera?.setPreviewCallback(null); camera?.stopPreview(); camera?.release() } catch (_: Exception) {}
            camera = null
        }
        dlg.setContentView(root); dlg.show()
    }

    private fun startStreamLoop(serverIp: String, target: String, sender: String) {
        thread {
            var conn: HttpURLConnection? = null
            try {
                conn = URL("http://$serverIp:8090/push_stream?reset=1").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"; conn.doOutput = true; conn.setChunkedStreamingMode(8192)
                val out = conn.outputStream
                AdminNetwork.sendCommand(serverIp, target, "live", "http://$serverIp:8090/live_stream", 0, 0, "🎥 بث مباشر — $sender")
                while (isStreaming) {
                    val jpg = latestJpeg
                    if (jpg != null) { out.write(jpg); out.flush() }
                    Thread.sleep(65)
                }
                out.close()
            } catch (_: Exception) {} finally { try { conn?.disconnect() } catch (_: Exception) {} }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicLevel(onLvl: (Int) -> Unit): java.util.concurrent.atomic.AtomicBoolean {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        thread {
            var rec: AudioRecord? = null
            try {
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min)
                rec.startRecording()
                val buf = ShortArray(min / 2)
                while (active.get()) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) {
                        var max = 0
                        for (i in 0 until n) { val v = kotlin.math.abs(buf[i].toInt()); if (v > max) max = v }
                        onLvl(minOf(100, (max * 100) / 18000))
                    }
                    Thread.sleep(70)
                }
            } catch (_: Exception) {} finally { try { rec?.stop(); rec?.release() } catch (_: Exception) {} }
        }
        return active
    }
}
