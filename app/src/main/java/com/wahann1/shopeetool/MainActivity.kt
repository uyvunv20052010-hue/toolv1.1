package com.wahann1.shopeetool

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.*

/** Màn hình setup: nền trắng chữ đen. */
class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = Prefs(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad); setBackgroundColor(Color.WHITE)
        }
        fun label(t: String) = TextView(this).apply { text = t; setTextColor(Color.BLACK); textSize = 15f; setPadding(0, pad / 2, 0, 0) }
        fun num(v: Int) = EditText(this).apply {
            setText(v.toString()); setTextColor(Color.BLACK); inputType = InputType.TYPE_CLASS_NUMBER
        }
        root.addView(TextView(this).apply { text = "SETUP TOOL"; setTextColor(Color.BLACK); textSize = 22f; gravity = Gravity.CENTER })
        root.addView(label("Chạy trong bao nhiêu phút")); val eRun = num(p.runMinutes); root.addView(eRun)
        val cSwipe = CheckBox(this).apply { text = "Tự lướt (khi không có ô xanh cần chờ nhận xu)"; setTextColor(Color.BLACK); isChecked = p.autoSwipe }
        root.addView(cSwipe)
        root.addView(label("Lướt 1 lần mỗi bao nhiêu giây (VD: 10)")); val eSwipe = num(p.autoSwipeSec); root.addView(eSwipe)
        root.addView(label("Độ trễ mỗi lần bấm (giây)")); val eTap = num(p.tapDelaySec); root.addView(eTap)
        val cSpin = CheckBox(this).apply { text = "Tự nhớ giờ vòng quay & quay lại live"; setTextColor(Color.BLACK); isChecked = p.autoSpin }
        root.addView(cSpin)

        fun save() {
            p.runMinutes = eRun.text.toString().toIntOrNull()?.coerceIn(1, 1440) ?: 60
            p.autoSwipeSec = eSwipe.text.toString().toIntOrNull()?.coerceIn(2, 300) ?: 10
            p.tapDelaySec = eTap.text.toString().toIntOrNull()?.coerceIn(1, 60) ?: 2
            p.autoSwipe = cSwipe.isChecked; p.autoSpin = cSpin.isChecked
        }
        root.addView(Button(this).apply {
            text = "1. Bật quyền Trợ năng (Accessibility)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        root.addView(Button(this).apply {
            text = "2. Lưu & mở Shopee, hiện cửa sổ tool"
            setOnClickListener {
                save()
                val svc = AutoService.instance
                if (svc == null) { Toast.makeText(context, "Chưa bật Trợ năng cho app này", Toast.LENGTH_LONG).show(); return@setOnClickListener }
                svc.showPanel()
                packageManager.getLaunchIntentForPackage("com.shopee.vn")?.let { startActivity(it) }
            }
        })
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Color.WHITE) })
    }
}
