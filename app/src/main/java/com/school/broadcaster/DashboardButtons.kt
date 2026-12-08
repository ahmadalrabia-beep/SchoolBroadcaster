package com.school.broadcaster

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.PowerManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread

object DashboardButtons {
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Suppress("DEPRECATION")
    fun bind(
        act: AppCompatActivity, handler: Handler, serverIp: String,
        fullName: String, roleName: String, lblConn: TextView,
        tvTotal: TextView, tvOn: TextView, tvOff: TextView,
        spTarget: Spinner, spMode: Spinner, spVoice: Spinner, spDur: Spinner,
        txtMsg: EditText, txtUrl: EditText, roomsContainer: LinearLayout,
        btnEmergency: Button, btnRadio: Button, btnSend: Button,
        getPickedUri: () -> Uri?
    ) {
        try {
            if (wakeLock?.isHeld != true) {
                val pm = act.getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SchoolAdmin::HeartbeatWake").apply { acquire() }
            }
            if (wifiLock?.isHeld != true) {
                val wm = act.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SchoolAdmin::HeartbeatWifi").apply { acquire() }
            }
        } catch (_: Exception) {}

        var roomsList = listOf<RoomItem>()
        val userTitle = "$fullName ($roleName)"
        fun getTarget(): String = if (spTarget.selectedItemPosition <= 0) "all" else roomsList.getOrNull(spTarget.selectedItemPosition - 1)?.id?.toString() ?: "all"

        btnEmergency.setOnClickListener {
            AlertDialog.Builder(act).setTitle("🚨 تأكيد تنبيه الطوارئ").setMessage("هل تريد قطع البث في جميع الفصول وإرسال تنبيه طوارئ عاجل الآن؟")
                .setPositiveButton("نعم، أرسل الآن") { _, _ ->
                    thread {
                        val ok = AdminNetwork.sendCommand(serverIp, "all", "emergency", "", 1, 0, "🚨 طوارئ ($fullName)")
                        handler.post { Toast.makeText(act, if (ok) "🚨 تم إرسال تنبيه الطوارئ لجميع الفصول!" else "❌ فشل الإرسال", Toast.LENGTH_LONG).show() }
                    }
                }.setNegativeButton("إلغاء", null).show()
        }

        btnRadio.setOnClickListener {
            if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101); return@setOnClickListener
            }
            if (MobileStreamer.isStreaming) {
                MobileStreamer.stopRadio(serverIp, getTarget(), userTitle) { live ->
                    handler.post { btnRadio.text = if (live) "⏹ إيقاف الإذاعة الصوتية الحية" else "🎙  بدء إذاعة صوتية حية من الجوال"; btnRadio.background = AdminUiHelper.cardBg(if (live) AdminUiHelper.RedAccent else Color.parseColor("#D97706"), 20f) }
                }
            } else {
                MobileStreamer.startRadio(serverIp, getTarget(), userTitle) { live ->
                    handler.post { btnRadio.text = if (live) "⏹ إيقاف الإذاعة الصوتية الحية" else "🎙  بدء إذاعة صوتية حية من الجوال"; btnRadio.background = AdminUiHelper.cardBg(if (live) AdminUiHelper.RedAccent else Color.parseColor("#D97706"), 20f) }
                }
            }
        }

        btnSend.setOnClickListener {
            if (MobileStreamer.isStreaming) MobileStreamer.stopRadio(serverIp, getTarget(), userTitle) {}
            DashboardActions.send(act, handler, serverIp, getTarget(), spMode.selectedItemPosition, txtMsg, txtUrl, getPickedUri(), spVoice.selectedItemPosition, spDur.selectedItemPosition, userTitle, btnSend)
        }

        thread {
            var first = true
            while (!act.isFinishing && !act.isDestroyed) {
                DashboardActions.loadRooms(act, handler, serverIp, userTitle, lblConn, tvTotal, tvOn, tvOff, spTarget, roomsContainer, first) { roomsList = it }
                first = false
                try { Thread.sleep(5000) } catch (_: Exception) { break }
            }
            try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
            try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Exception) {}
        }
    }
}
