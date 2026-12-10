package com.wahann1.shopeetool

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Luồng chạy (mỗi vòng tick):
 *  1. Thấy nút "Nhận" xu  -> bấm.
 *  2. Thấy đồng hồ vòng quay "Bắt đầu trong mm:ss" -> ghi nhớ giờ quay của live này.
 *  3. Có live khác sắp tới giờ quay (<=20s) và live đó là live trước -> vuốt ngược quay về.
 *  4. Ô xanh "Xem 10 mins để nhận 300 Xu" (mốc dài) -> đứng chờ rồi bấm nhận.
 *     Mốc "Xem 1 phút" không cần treo; không thấy ô xanh -> cứ tự lướt theo chu kỳ (VD 10s/lần).
 */
class AutoService : AccessibilityService() {
    companion object { @Volatile var instance: AutoService? = null; const val PKG = "com.shopee.vn" }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager

    // cửa sổ nổi: bảng đầy đủ + bong bóng thu nhỏ (cả hai đều kéo thả được)
    private var panel: View? = null
    private var bubble: TextView? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var minimized = false
    private var status: TextView? = null
    private var runBtn: Button? = null

    private var running = false
    private var endAt = 0L
    private var lastSwipe = 0L
    private var stayStart = 0L
    private var claimedHere = false
    private var coins = 0
    private var curKey = ""
    private val history = ArrayDeque<String>()
    private val spinAt = HashMap<String, Long>() // liveKey -> thời điểm vòng quay bắt đầu

    private val longRe = Regex("Xem\\s*(\\d+)\\s*(?:mins?|phút|phut)", RegexOption.IGNORE_CASE)

    override fun onServiceConnected() { instance = this; prefs = Prefs(this); wm = getSystemService(WINDOW_SERVICE) as WindowManager; showPanel() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { stopRun(); removePanel(); instance = null; super.onDestroy() }

    // ---------- Cửa sổ nhỏ nổi ----------
    fun showPanel() {
        if (panel != null) { if (minimized) expandPanel(); return }
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 12 * dp; setStroke((1 * dp).toInt(), 0xFFBBBBBB.toInt()) }
            setPadding((8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply { text = "Shopee Tool"; setTextColor(Color.BLACK); textSize = 13f; typeface = Typeface.DEFAULT_BOLD; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; textSize = 11f; minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), 0)
            layoutParams = LinearLayout.LayoutParams(-2, (32 * dp).toInt()).apply { leftMargin = (4 * dp).toInt() }
            setOnClickListener { f() }
        }
        val bMin = btn("—") { minimizePanel() }
        val bRun = btn("▶") {}
        bRun.setOnClickListener { if (running) stopRun() else startRun() }
        runBtn = bRun
        val bX = btn("✕") { stopRun(); removePanel() }
        bar.addView(title); bar.addView(bMin); bar.addView(bRun); bar.addView(bX)
        status = TextView(this).apply { text = "Sẵn sàng. Bấm ▶ để chạy.\nKéo vào chữ/khoảng trắng để di chuyển."; setTextColor(Color.BLACK); textSize = 12f }
        root.addView(bar); root.addView(status)

        val plp = WindowManager.LayoutParams(
            (240 * dp).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = (20 * dp).toInt(); y = (120 * dp).toInt() }

        val bb = TextView(this).apply {
            text = "S"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD
        }
        val blp = WindowManager.LayoutParams(
            (46 * dp).toInt(), (46 * dp).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = plp.x; y = plp.y }

        // kéo thả: bảng (chạm vào chữ/khoảng trống), bong bóng (chạm = mở lại bảng)
        makeDraggable(root, plp, null)
        makeDraggable(bb, blp) { expandPanel() }

        panel = root; bubble = bb; panelLp = plp; bubbleLp = blp; minimized = false
        wm.addView(root, plp)
        refreshUi()
    }

    private fun makeDraggable(v: View, lp: WindowManager.LayoutParams, onTap: (() -> Unit)?) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        v.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - sx; val dy = ev.rawY - sy
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) moveTo(v, lp, ox + dx.toInt(), oy + dy.toInt())
                }
                MotionEvent.ACTION_UP -> { if (!moved) onTap?.invoke() }
            }
            true
        }
    }

    private fun moveTo(v: View, lp: WindowManager.LayoutParams, x: Int, y: Int) {
        val m = resources.displayMetrics
        lp.x = x.coerceIn(0, (m.widthPixels - v.width).coerceAtLeast(0))
        lp.y = y.coerceIn(0, (m.heightPixels - v.height).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(v, lp) }
    }

    /** Thu nhỏ thành bong bóng tròn "S" (kéo đi đâu cũng được, chạm để mở lại). */
    private fun minimizePanel() {
        val p = panel ?: return; val b = bubble ?: return
        val plp = panelLp ?: return; val blp = bubbleLp ?: return
        if (minimized) return
        blp.x = plp.x; blp.y = plp.y
        runCatching { wm.removeView(p) }
        runCatching { wm.addView(b, blp) }
        minimized = true; refreshUi()
    }

    private fun expandPanel() {
        val p = panel ?: return; val b = bubble ?: return
        val plp = panelLp ?: return; val blp = bubbleLp ?: return
        if (!minimized) return
        plp.x = blp.x; plp.y = blp.y
        runCatching { wm.removeView(b) }
        runCatching { wm.addView(p, plp) }
        minimized = false; refreshUi()
    }

    private fun removePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        bubble?.let { runCatching { wm.removeView(it) } }
        panel = null; bubble = null; panelLp = null; bubbleLp = null; minimized = false
    }

    /** Cập nhật nút ▶/⏸ và màu bong bóng (xanh = đang chạy, cam = đang dừng). */
    private fun refreshUi() {
        h.post {
            runBtn?.text = if (running) "⏸" else "▶"
            val dp = resources.displayMetrics.density
            bubble?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (running) 0xFF2E9E4F.toInt() else 0xFFEE4D2D.toInt())
                setStroke((2 * dp).toInt(), Color.WHITE)
            }
        }
    }

    private fun setStatus(s: String) { h.post { status?.text = "$s\nXu ghi nhận: $coins lần nhận" } }

    // ---------- Điều khiển ----------
    private fun startRun() {
        prefs = Prefs(this)
        running = true; endAt = System.currentTimeMillis() + prefs.runMinutes * 60_000L
        lastSwipe = System.currentTimeMillis(); stayStart = lastSwipe; claimedHere = false
        refreshUi()
        h.post(::tick)
    }
    private fun stopRun() { running = false; h.removeCallbacksAndMessages(null); refreshUi(); setStatus("Đã dừng.") }

    private fun longRewardMinutes(s: String): Int? {
        if (!s.contains("nhận", ignoreCase = true)) return null
        val v = longRe.find(s)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (v >= 2) v else null   // "Xem 1 phút" không cần treo -> bỏ qua
    }

    private fun tick() {
        if (!running) return
        val now = System.currentTimeMillis()
        if (now > endAt) { stopRun(); setStatus("Hết thời gian chạy."); return }
        val root = rootInActiveWindow
        if (root == null || root.packageName?.toString() != PKG) { setStatus("Chờ mở app Shopee..."); h.postDelayed(::tick, 2000); return }

        val nodes = ArrayList<AccessibilityNodeInfo>(); collect(root, nodes)
        fun txt(n: AccessibilityNodeInfo) = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim()

        // khoá định danh live: dòng ngay trước "xxx người xem"
        val viewerIdx = nodes.indexOfFirst { Regex("\\d+\\s*người xem", RegexOption.IGNORE_CASE).containsMatchIn(txt(it)) }
        val key = if (viewerIdx > 0) txt(nodes[viewerIdx - 1]) else ""
        if (key.isNotEmpty() && key != curKey) {
            if (curKey.isNotEmpty()) { history.addLast(curKey); if (history.size > 20) history.removeFirst() }
            curKey = key; stayStart = now; claimedHere = false
        }

        // 2. vòng quay
        if (prefs.autoSpin) {
            nodes.forEach { n ->
                Regex("Bắt đầu trong\\s*(\\d+):(\\d+)").find(txt(n))?.let { m ->
                    val sec = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
                    if (curKey.isNotEmpty()) spinAt[curKey] = now + sec * 1000L
                }
            }
            nodes.firstOrNull { txt(it).equals("Quay", true) || txt(it).equals("Quay ngay", true) }?.let { tapNode(it); setStatus("Bấm vòng quay"); h.postDelayed(::tick, prefs.tapDelaySec * 1000L); return }
            // 3. quay về live sắp đến giờ quay
            val prev = history.lastOrNull()
            val t = prev?.let { spinAt[it] }
            if (t != null && t - now in 0..20_000 && now - lastSwipe > 3000) {
                swipe(down = true); lastSwipe = now; history.removeLastOrNull(); setStatus("Quay lại live sắp tới giờ quay"); h.postDelayed(::tick, 2500); return
            }
        }

        // 1. nút nhận xu
        val claim = nodes.firstOrNull { val s = txt(it); s.equals("Nhận", true) || s.equals("Nhận xu", true) || s.equals("Nhận ngay", true) }
        if (claim != null) {
            tapNode(claim); coins++; claimedHere = true
            setStatus("Đã bấm nhận xu"); h.postDelayed(::tick, prefs.tapDelaySec * 1000L); return
        }

        // 4. ô xanh (mốc dài "Xem 10 mins để nhận") mới cần chờ; còn lại cứ tự lướt theo chu kỳ
        val longMin = nodes.mapNotNull { longRewardMinutes(txt(it)) }.maxOrNull()
        val stayedMs = now - stayStart
        val waitMs = if (longMin != null) (longMin + 1) * 60_000L else 0L
        val waiting = longMin != null && !claimedHere && stayedMs < waitMs
        val swipeEveryMs = prefs.autoSwipeSec * 1000L
        if (waiting) {
            setStatus("Ô xanh ${longMin}p: đang chờ nhận xu (đã chờ ${stayedMs / 1000}s)")
        } else if (prefs.autoSwipe && now - lastSwipe >= swipeEveryMs) {
            swipe(down = false); lastSwipe = now; stayStart = now; claimedHere = false
            setStatus(if (longMin != null) "Hết chờ ô xanh, lướt tiếp" else "Không thấy ô xanh, tự lướt")
        } else if (prefs.autoSwipe) {
            setStatus("Tự lướt sau ${((swipeEveryMs - (now - lastSwipe)) / 1000).coerceAtLeast(0)}s")
        } else {
            setStatus("Đang xem (tự lướt đang tắt)")
        }
        h.postDelayed(::tick, 1000)
    }

    // ---------- Tiện ích ----------
    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (n == null) return
        if (!n.text.isNullOrEmpty() || !n.contentDescription.isNullOrEmpty()) out.add(n)
        for (i in 0 until n.childCount) collect(n.getChild(i), out)
    }
    private fun tapNode(n: AccessibilityNodeInfo) {
        var c: AccessibilityNodeInfo? = n
        while (c != null) { if (c.isClickable && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return; c = c.parent }
        val r = Rect(); n.getBoundsInScreen(r); tap(r.centerX().toFloat(), r.centerY().toFloat())
    }
    private fun tap(x: Float, y: Float) {
        val p = Path().apply { moveTo(x, y) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null)
    }
    private fun swipe(down: Boolean) {
        val m = resources.displayMetrics; val x = m.widthPixels / 2f
        val a = m.heightPixels * (if (down) 0.3f else 0.7f); val b = m.heightPixels * (if (down) 0.7f else 0.3f)
        val p = Path().apply { moveTo(x, a); lineTo(x, b) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 350)).build(), null, null)
    }
}
