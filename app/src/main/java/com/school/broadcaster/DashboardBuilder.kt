package com.school.broadcaster

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object DashboardBuilder {
    var pickedUri: Uri? = null
    var lblPickedFile: TextView? = null
    var spDurRef: Spinner? = null
    var spRepeatRef: Spinner? = null
    var lblDurTitleRef: TextView? = null
    var isVideoOrAudioPicked: Boolean = false

    fun onFilePicked(act: AppCompatActivity, uri: Uri?) {
        if (uri != null) {
            pickedUri = uri
            val fname = DashboardActions.getFileName(act, uri)
            lblPickedFile?.text = "📎 $fname"
            lblPickedFile?.setTextColor(AdminUiHelper.Emerald)
            isVideoOrAudioPicked = fname.endsWith(".mp4", true) || fname.endsWith(".mp3", true) || fname.endsWith(".wav", true)
            updateDurationOrRepeatVisibility()
        }
    }

    private fun updateDurationOrRepeatVisibility() {
        if (isVideoOrAudioPicked) {
            lblDurTitleRef?.text = "عدد مرات التكرار:"
            spDurRef?.visibility = View.GONE
            spRepeatRef?.visibility = View.VISIBLE
        } else {
            lblDurTitleRef?.text = "مدة العرض:"
            spRepeatRef?.visibility = View.GONE
            spDurRef?.visibility = View.VISIBLE
        }
    }

    fun show(act: AppCompatActivity, serverIp: String, fullName: String, roleName: String, appVersion: String, filePicker: ActivityResultLauncher<String>, onLogout: () -> Unit) {
        val handler = Handler(Looper.getMainLooper()); pickedUri = null; isVideoOrAudioPicked = false
        val scroll = ScrollView(act).apply { setBackgroundColor(AdminUiHelper.SlateBg) }
        val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 40) }

        val topBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = AdminUiHelper.cardBg(AdminUiHelper.DarkTeal, 22f, AdminUiHelper.DarkTeal)
            setPadding(28, 24, 28, 24); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 22) }
        }
        val userBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        userBox.addView(TextView(act).apply { text = "👤 $fullName ($roleName)  |  $appVersion"; textSize = 15f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD })
        val lblConn = TextView(act).apply { text = "⏳ جاري التحقق من الاتصال بالسيرفر..."; textSize = 12f; setTextColor(Color.parseColor("#99F6E4")); setPadding(0, 6, 0, 0) }
        userBox.addView(lblConn)
        topBar.addView(userBox)
        topBar.addView(AdminUiHelper.makeBtn(act, "خروج", AdminUiHelper.RedAccent).apply {
            setOnClickListener {
                thread {
                    try {
                        val mac = URLEncoder.encode(AdminNetwork.getDeviceMac(act), "UTF-8")
                        val c = URL("http://$serverIp:8090/api/logout?mac=$mac").openConnection() as HttpURLConnection
                        c.connectTimeout = 1500; c.readTimeout = 1500; c.responseCode; c.disconnect()
                    } catch (_: Exception) {}
                }
                onLogout()
            }
        })
        root.addView(topBar)

        val statsRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 22) } }
        val (bTotal, tvTotal) = AdminUiHelper.makeStatBox(act, "الإجمالي", AdminUiHelper.DarkTeal)
        val (bOn, tvOn) = AdminUiHelper.makeStatBox(act, "المتصلة", AdminUiHelper.Emerald)
        val (bOff, tvOff) = AdminUiHelper.makeStatBox(act, "غير متصلة", AdminUiHelper.RedAccent)
        statsRow.addView(bTotal); statsRow.addView(bOn); statsRow.addView(bOff); root.addView(statsRow)

        val btnEmergency = AdminUiHelper.makeBtn(act, "🚨  تنبيه طوارئ عاجل لجميع الفصول", Color.parseColor("#991B1B")).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 14) }
        }
        root.addView(btnEmergency)

        val btnRadio = AdminUiHelper.makeBtn(act, "🎙  بدء إذاعة صوتية حية من الجوال", Color.parseColor("#D97706")).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 22) }
        }
        root.addView(btnRadio)

        val card = AdminUiHelper.makeCard(act)
        val spTarget = Spinner(act); val spMode = Spinner(act); val spVoice = Spinner(act); val spDur = Spinner(act); val spRepeat = Spinner(act)
        spMode.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf(
            "إعلان نصي + نطق صوتي طبيعي",
            "إعلان نصي فقط + نغمة تنبيه",
            "رابط فيديو / بث (يوتيوب، تيك توك، ريلز)",
            "ملف صورة أو فيديو أو صوت من الجوال",
            "إنهاء العرض (شاشة الساعة)"
        ))
        spVoice.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf("الصوت الطبيعي القياسي"))
        spDur.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf("30 ثانية", "دقيقة واحدة (60 ثانية)", "دقيقتان (120 ثانية)", "5 دقائق (300 ثانية)", "مفتوح (بدون مؤقت)"))
        spDur.setSelection(1)
        spRepeat.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf("مرة واحدة (بحسب طول المقطع)", "تكرار مرتين (2)", "تكرار 3 مرات (3)", "تكرار 5 مرات (5)"))
        spRepeat.visibility = View.GONE

        val txtMsg = EditText(act).apply { hint = "اكتب نص الإعلان هنا..."; minLines = 2; background = AdminUiHelper.cardBg(Color.WHITE, 16f); setPadding(24, 20, 24, 20) }
        val linkBox = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        val txtUrl = EditText(act).apply { hint = "https://..."; layoutParams = LinearLayout.LayoutParams(0, -2, 1f); background = AdminUiHelper.cardBg(Color.WHITE, 16f); setPadding(24, 20, 24, 20); layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val btnPaste = AdminUiHelper.makeBtn(act, "📋 لصق", AdminUiHelper.DarkTeal).apply { setOnClickListener { val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; txtUrl.setText(cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: "") } }
        linkBox.addView(txtUrl); linkBox.addView(btnPaste)

        val fileBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val btnPick = AdminUiHelper.makeBtn(act, "📁 اختيار صورة أو فيديو أو صوت من الجوال", Color.parseColor("#475569")).apply { setOnClickListener { filePicker.launch("*/*") } }
        lblPickedFile = TextView(act).apply { text = "لم يتم اختيار ملف بعد"; textSize = 13f; setTextColor(Color.GRAY); setPadding(0, 10, 0, 10) }
        fileBox.addView(btnPick); fileBox.addView(lblPickedFile!!)

        val lblV = AdminUiHelper.makeLabel(act, "الصوت المعتمد:")
        val lblD = AdminUiHelper.makeLabel(act, "مدة العرض:")
        spDurRef = spDur; spRepeatRef = spRepeat; lblDurTitleRef = lblD
        val btnSend = AdminUiHelper.makeBtn(act, "🚀 تنفيذ الإرسال الآن", AdminUiHelper.Emerald).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 24, 0, 0) } }

        spMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(p: AdapterView<*>?) {}
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val isText = (pos == 0 || pos == 1)
                txtMsg.visibility = if (isText) View.VISIBLE else View.GONE
                lblV.visibility = if (pos == 0) View.VISIBLE else View.GONE
                spVoice.visibility = if (pos == 0) View.VISIBLE else View.GONE
                linkBox.visibility = if (pos == 2) View.VISIBLE else View.GONE
                fileBox.visibility = if (pos == 3) View.VISIBLE else View.GONE
                val showDur = (isText || pos == 3)
                lblD.visibility = if (showDur) View.VISIBLE else View.GONE
                if (!showDur) {
                    spDur.visibility = View.GONE
                    spRepeat.visibility = View.GONE
                } else if (pos == 3) {
                    updateDurationOrRepeatVisibility()
                } else {
                    lblD.text = "مدة العرض:"
                    spRepeat.visibility = View.GONE
                    spDur.visibility = View.VISIBLE
                }
            }
        }

        card.addView(AdminUiHelper.makeLabel(act, "الشاشة المستهدفة:")); card.addView(spTarget); card.addView(AdminUiHelper.makeLabel(act, "نوع العرض:")); card.addView(spMode)
        card.addView(txtMsg); card.addView(linkBox); card.addView(fileBox); card.addView(lblV); card.addView(spVoice); card.addView(lblD); card.addView(spDur); card.addView(spRepeat); card.addView(btnSend)
        root.addView(card)

        val roomsCard = AdminUiHelper.makeCard(act); roomsCard.addView(AdminUiHelper.makeLabel(act, "📋 حالة شاشات الفصول:"))
        val roomsContainer = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }; roomsCard.addView(roomsContainer); root.addView(roomsCard)
        scroll.addView(root); act.setContentView(scroll)

        DashboardButtons.bind(act, handler, serverIp, fullName, roleName, lblConn, tvTotal, tvOn, tvOff, spTarget, spMode, spVoice, spDur, txtMsg, txtUrl, roomsContainer, btnEmergency, btnRadio, btnSend) { pickedUri }
    }
}
