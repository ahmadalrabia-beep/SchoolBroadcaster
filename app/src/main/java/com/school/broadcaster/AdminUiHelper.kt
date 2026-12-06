package com.school.broadcaster

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*

object AdminUiHelper {
    val DarkTeal = Color.parseColor("#0E3A40")
    val Emerald = Color.parseColor("#0D9488")
    val SlateBg = Color.parseColor("#F1F5F9")
    val RedAccent = Color.parseColor("#DC2626")

    fun cardBg(color: Int = Color.WHITE, radius: Float = 24f, strokeColor: Int = Color.parseColor("#E2E8F0")): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            setStroke(2, strokeColor)
        }
    }

    fun makeCard(ctx: Context): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(36, 30, 36, 30)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 26) }
        }
    }

    fun makeBtn(ctx: Context, label: String, bgColor: Int): Button {
        return Button(ctx).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = GradientDrawable().apply { setColor(bgColor); cornerRadius = 20f }
            setPadding(24, 24, 24, 24)
        }
    }

    fun makeStatBox(ctx: Context, title: String, bgColor: Int): Pair<LinearLayout, TextView> {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(bgColor); cornerRadius = 22f }
            setPadding(16, 22, 16, 22)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(8, 0, 8, 0) }
        }
        val numTv = TextView(ctx).apply {
            text = "0"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val titleTv = TextView(ctx).apply {
            text = title
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
            gravity = Gravity.CENTER
        }
        box.addView(numTv); box.addView(titleTv)
        return Pair(box, numTv)
    }

    fun makeLabel(ctx: Context, txt: String): TextView {
        return TextView(ctx).apply {
            text = txt
            textSize = 14f
            setTextColor(DarkTeal)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 12, 0, 8)
        }
    }
}
