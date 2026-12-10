package com.school.broadcaster

import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.provider.OpenableColumns
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

object DashboardActions {
    fun getFileName(act: AppCompatActivity, uri: Uri): String {
        var name = "file.jpg"
        act.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) name = c.getString(idx)
        }
        return name
    }

    fun send(
        act: AppCompatActivity, handler: Handler, serverIp: String, target: String,
        mIdx: Int, txtMsg: EditText, txtUrl: EditText, pickedUri: Uri?,
        voiceIdx: Int, durIdx: Int, sender: String, btnSend: Button
    ) {
        val isText = (mIdx == 0 || mIdx == 1)
        val mode = when (mIdx) { 0, 1 -> "text"; 2 -> "live"; 3 -> "media"; else -> "idle" }
        val textVal = if (isText) txtMsg.text.toString().trim() else if (mIdx == 2) txtUrl.text.toString().trim() else ""
        val durSec = when (durIdx) { 0 -> 30; 1 -> 60; 2 -> 120; 3 -> 300; else -> 0 }
        val voiceParam = if (mIdx == 1) -1 else 0
        val repeatCount = if (DashboardBuilder.spRepeatRef?.visibility == View.VISIBLE) {
            when (DashboardBuilder.spRepeatRef?.selectedItemPosition ?: 0) { 1 -> 2; 2 -> 3; 3 -> 5; else -> 1 }
        } else 1

        if (isText && textVal.isEmpty()) { Toast.makeText(act, "اكتب نص الإعلان أولاً", Toast.LENGTH_SHORT).show(); return }
        if (mIdx == 2 && textVal.isEmpty()) { Toast.makeText(act, "ألصق رابط الفيديو أولاً", Toast.LENGTH_SHORT).show(); return }
        if (mIdx == 3 && pickedUri == null) { Toast.makeText(act, "اختر ملفاً من الجوال أولاً", Toast.LENGTH_SHORT).show(); return }

        btnSend.isEnabled = false; btnSend.text = "⏳ جاري الإرسال..."
        thread {
            val stream = if (mIdx == 3 && pickedUri != null) act.contentResolver.openInputStream(pickedUri) else null
            val ext = if (mIdx == 3 && pickedUri != null) "." + getFileName(act, pickedUri).substringAfterLast('.', "jpg") else ""
            val finalTarget = if (repeatCount > 1) "$target&repeat=$repeatCount" else target
            val ok = AdminNetwork.sendCommand(serverIp, finalTarget, mode, textVal, voiceParam, durSec, sender, stream, ext)
            handler.post {
                btnSend.isEnabled = true; btnSend.text = "🚀 تنفيذ الإرسال الآن"
                if (ok) {
                    Toast.makeText(act, "✅ تم الإرسال بنجاح!", Toast.LENGTH_SHORT).show()
                    if (isText) txtMsg.setText("")
                    if (mIdx == 2) txtUrl.setText("")
                }
                else Toast.makeText(act, "❌ فشل الإرسال، تحقق من الاتصال", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun loadRooms(
        act: AppCompatActivity, handler: Handler, serverIp: String, userTitle: String, lblConn: TextView,
        tvTotal: TextView, tvOn: TextView, tvOff: TextView, spTarget: Spinner,
        roomsContainer: LinearLayout, firstLoad: Boolean, onLoaded: (List<RoomItem>) -> Unit
    ) {
        thread {
            val list = AdminNetwork.fetchRooms(act, serverIp, userTitle)
            handler.post {
                if (list == null) {
                    lblConn.text = "⚠ السيرفر غير متصل ($serverIp) — جاري إعادة المحاولة..."
                    lblConn.setTextColor(Color.parseColor("#FCA5A5"))
                    return@post
                }
                lblConn.text = "● متصل بالسيرفر المركزي ($serverIp)"
                lblConn.setTextColor(Color.parseColor("#4ADE80"))

                onLoaded(list)
                val onCnt = list.count { it.online }
                tvTotal.text = list.size.toString(); tvOn.text = onCnt.toString(); tvOff.text = (list.size - onCnt).toString()
                if (firstLoad || spTarget.adapter == null || spTarget.count != list.size + 1) {
                    val names = mutableListOf("جميع الشاشات (${list.size})").apply { addAll(list.map { "${it.id} - ${it.name}" }) }
                    spTarget.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, names)
                }
                roomsContainer.removeAllViews()
                for (r in list) {
                    val modeAr = when (r.mode) {
                        "emergency" -> "🚨 تنبيه طوارئ عاجل"
                        "error" -> "⚠ تعذر تشغيل الرابط (عاد للساعة)"
                        "text" -> "📢 إعلان نصي / تنبيه"
                        "media" -> "🖼 عرض صورة / ملف"
                        "live" -> "📺 بث مباشر / فيديو"
                        else -> "🕒 وضع الساعة (انتظار)"
                    }
                    roomsContainer.addView(TextView(act).apply {
                        text = (if (r.online) "🟢 " else "🔴 ") + "${r.name}  —  ($modeAr)"
                        textSize = 14f; setTextColor(if (r.online) AdminUiHelper.Emerald else AdminUiHelper.RedAccent); setPadding(0, 10, 0, 10)
                    })
                }
            }
        }
    }
}
