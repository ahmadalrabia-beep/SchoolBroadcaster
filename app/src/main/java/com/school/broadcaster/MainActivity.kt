package com.school.broadcaster

import android.graphics.Color
import android.graphics.Typeface
import android.os.*
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val appVersion = "v3.6"
    private var serverIp = ""
    private var fullName = ""
    private var roleName = ""
    private val handler = Handler(Looper.getMainLooper())

    private val filePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        DashboardBuilder.onFilePicked(this, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val prefs = getSharedPreferences("SchoolAdmin", MODE_PRIVATE)
        serverIp = prefs.getString("serverIp", "") ?: ""
        fullName = prefs.getString("fullName", "") ?: ""
        roleName = prefs.getString("roleName", "") ?: ""

        if (serverIp.isNotEmpty() && fullName.isNotEmpty()) openDashboard()
        else showLoginScreen()
    }

    private fun openDashboard() {
        DashboardBuilder.show(this, serverIp, fullName, roleName, appVersion, filePicker) {
            getSharedPreferences("SchoolAdmin", MODE_PRIVATE).edit().clear().apply()
            showLoginScreen()
        }
    }

    private fun showLoginScreen() {
        val scroll = ScrollView(this).apply { setBackgroundColor(AdminUiHelper.SlateBg) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 60, 44, 40) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = AdminUiHelper.cardBg(AdminUiHelper.DarkTeal, 28f, AdminUiHelper.DarkTeal)
            setPadding(30, 45, 30, 45); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 32) }
        }
        header.addView(TextView(this).apply { text = "🏫 البث المدرسي الذكي"; textSize = 24f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
        header.addView(TextView(this).apply { text = "ثانوية دار الحكمة بالقطيف — بوابة الإدارة ($appVersion)"; textSize = 14f; setTextColor(Color.parseColor("#99F6E4")); gravity = Gravity.CENTER; setPadding(0, 10, 0, 0) })
        root.addView(header)

        val card = AdminUiHelper.makeCard(this)
        val txtIp = EditText(this).apply { hint = "10.5.50.149"; setText(serverIp); background = AdminUiHelper.cardBg(Color.WHITE, 16f); setPadding(28, 24, 28, 24); layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val lblScan = TextView(this).apply { text = "⏳ جاري البحث التلقائي عن السيرفر..."; textSize = 13f; setTextColor(AdminUiHelper.Emerald); setPadding(0, 8, 0, 16) }
        val txtUser = EditText(this).apply { hint = "اسم المستخدم (admin / wakeel / morshed)"; background = AdminUiHelper.cardBg(Color.WHITE, 16f); setPadding(28, 24, 28, 24); layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val txtPass = EditText(this).apply { hint = "كلمة المرور"; inputType = 129; background = AdminUiHelper.cardBg(Color.WHITE, 16f); setPadding(28, 24, 28, 24); layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val btnLogin = AdminUiHelper.makeBtn(this, "🔐 دخول إلى لوحة التحكم", AdminUiHelper.Emerald).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 28, 0, 0) }
        }

        card.addView(AdminUiHelper.makeLabel(this, "عنوان IP السيرفر المركزي:")); card.addView(txtIp); card.addView(lblScan)
        card.addView(AdminUiHelper.makeLabel(this, "اسم المستخدم:")); card.addView(txtUser)
        card.addView(AdminUiHelper.makeLabel(this, "كلمة المرور:")); card.addView(txtPass); card.addView(btnLogin)
        root.addView(card); scroll.addView(root); setContentView(scroll)

        AdminNetwork.autoDiscover { foundIp ->
            handler.post { if (txtIp.text.isEmpty()) txtIp.setText(foundIp); lblScan.text = "✅ تم اكتشاف السيرفر تلقائياً: $foundIp" }
        }

        btnLogin.setOnClickListener {
            val ip = txtIp.text.toString().trim()
            val u = txtUser.text.toString().trim()
            val p = txtPass.text.toString().trim()
            if (ip.isEmpty() || u.isEmpty() || p.isEmpty()) { Toast.makeText(this, "يرجى تعبئة جميع الحقول", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            btnLogin.isEnabled = false; btnLogin.text = "⏳ جاري التحقق..."
            thread {
                val res = AdminNetwork.login(ip, u, p)
                handler.post {
                    btnLogin.isEnabled = true; btnLogin.text = "🔐 دخول إلى لوحة التحكم"
                    if (res != null) {
                        serverIp = ip; fullName = res.first; roleName = res.second
                        getSharedPreferences("SchoolAdmin", MODE_PRIVATE).edit().putString("serverIp", ip).putString("fullName", fullName).putString("roleName", roleName).apply()
                        openDashboard()
                    } else Toast.makeText(this, "❌ بيانات الدخول غير صحيحة أو السيرفر غير متصل", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
