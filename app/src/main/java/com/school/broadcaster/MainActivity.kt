package com.school.broadcaster

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var txtServer: EditText
    private lateinit var btnStream: Button
    private lateinit var lblStatus: TextView
    private var engine: StreamEngine? = null
    private var useFrontCamera = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences("Broadcaster", MODE_PRIVATE)
        val savedIp = prefs.getString("serverIp", "") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B132B"))
            setPadding(32, 42, 32, 32)
        }

        val title = TextView(this).apply {
            text = "استوديو البث المباشر — دار الحكمة (v2.0)"
            textSize = 20f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setPadding(0, 0, 0, 22)
        }

        val ipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        txtServer = EditText(this).apply {
            setText(savedIp); hint = "جاري البحث عن السيرفر..."; setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY); setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 18, 24, 18); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val btnScan = Button(this).apply {
            text = "🔍 بحث"; setBackgroundColor(Color.parseColor("#0284C7")); setTextColor(Color.WHITE)
            setOnClickListener { autoFindServer(prefs) }
        }
        val btnFlip = Button(this).apply {
            text = "🔄 قلب الكاميرا"; setBackgroundColor(Color.parseColor("#334155")); setTextColor(Color.WHITE)
            setOnClickListener {
                useFrontCamera = !useFrontCamera
                bindCamera(engine?.isStreaming == true)
            }
        }
        ipRow.addView(txtServer); ipRow.addView(btnScan); ipRow.addView(btnFlip)

        previewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(0, 24, 0, 24) }
        }

        lblStatus = TextView(this).apply {
            text = "جاري البحث التلقائي عن سيرفر المدرسة..."; textSize = 15f; setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER; setPadding(0, 0, 0, 16)
        }

        btnStream = Button(this).apply {
            text = "▶ بدء البث المباشر الآن"; textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(Color.parseColor("#16A34A")); setPadding(0, 24, 0, 24)
            setOnClickListener {
                if (engine?.isStreaming == true) {
                    engine?.stop(); engine = null
                    text = "▶ بدء البث المباشر الآن"; setBackgroundColor(Color.parseColor("#16A34A"))
                    lblStatus.text = "تم إيقاف البث المباشر"
                    bindCamera(false)
                } else {
                    val ip = txtServer.text.toString().trim()
                    if (ip.isEmpty()) { lblStatus.text = "يرجى انتظار اكتشاف السيرفر أو كتابة الـ IP"; return@setOnClickListener }
                    prefs.edit().putString("serverIp", ip).apply()
                    engine = StreamEngine("http://$ip") { st -> runOnUiThread { lblStatus.text = st } }
                    bindCamera(true)
                    engine?.start()
                    text = "⏹ إيقاف البث المباشر"; setBackgroundColor(Color.parseColor("#DC2626"))
                }
            }
        }

        root.addView(title); root.addView(ipRow); root.addView(previewView); root.addView(lblStatus); root.addView(btnStream)
        setContentView(root)

        autoFindServer(prefs)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 10)
        } else {
            bindCamera(false)
        }
    }

    private fun autoFindServer(prefs: android.content.SharedPreferences) {
        lblStatus.text = "🔍 جاري البحث التلقائي عن السيرفر..."
        StreamEngine.findServerIP { ip ->
            runOnUiThread {
                txtServer.setText(ip)
                prefs.edit().putString("serverIp", ip).apply()
                lblStatus.text = "● تم اكتشاف السيرفر بنجاح: $ip"
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        bindCamera(false)
    }

    private fun bindCamera(withStream: Boolean) {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                provider.unbindAll()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                if (withStream && engine != null) {
                    val surface = engine!!.getOrCreateSurface(1280, 720)
                    if (surface != null) {
                        val streamUseCase = Preview.Builder().setTargetResolution(Size(1280, 720)).build().also {
                            it.setSurfaceProvider { req -> req.provideSurface(surface, ContextCompat.getMainExecutor(this)) {} }
                        }
                        provider.bindToLifecycle(this, selector, preview, streamUseCase)
                    }
                } else {
                    provider.bindToLifecycle(this, selector, preview)
                }
            } catch (e: Exception) {
                lblStatus.text = "⚠ خطأ في الكاميرا: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }
}
