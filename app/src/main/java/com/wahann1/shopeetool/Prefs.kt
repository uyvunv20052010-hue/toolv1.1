package com.wahann1.shopeetool

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    var runMinutes: Int get() = sp.getInt("runMinutes", 60); set(v) = sp.edit().putInt("runMinutes", v).apply()
    var tapDelaySec: Int get() = sp.getInt("tapDelay", 2); set(v) = sp.edit().putInt("tapDelay", v).apply()
    /** Tự lướt: bật/tắt và chu kỳ lướt (giây). Mặc định 10s lướt 1 lần. */
    var autoSwipe: Boolean get() = sp.getBoolean("autoSwipe", true); set(v) = sp.edit().putBoolean("autoSwipe", v).apply()
    var autoSwipeSec: Int get() = sp.getInt("autoSwipeSec", 10); set(v) = sp.edit().putInt("autoSwipeSec", v).apply()
    var autoSpin: Boolean get() = sp.getBoolean("autoSpin", true); set(v) = sp.edit().putBoolean("autoSpin", v).apply()
}
