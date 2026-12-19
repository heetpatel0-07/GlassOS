package com.vk.glassos

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

// ====================== Icon drawing (iOS style glyphs) ======================

object Glyphs {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun tri(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        val p = Path()
        p.moveTo(x1, y1)
        p.lineTo(x2, y2)
        p.lineTo(x3, y3)
        p.close()
        c.drawPath(p, fillP)
    }

    private fun arrowHead(c: Canvas, cx: Float, cy: Float, r: Float, deg: Float) {
        val t = Math.toRadians(deg.toDouble())
        val px = (cx + r * Math.cos(t)).toFloat()
        val py = (cy + r * Math.sin(t)).toFloat()
        val dx = (-Math.sin(t)).toFloat()
        val dy = Math.cos(t).toFloat()
        val rx = Math.cos(t).toFloat()
        val ry = Math.sin(t).toFloat()
        tri(
            c,
            px + dx * 9f, py + dy * 9f,
            px + rx * 8f, py + ry * 8f,
            px - rx * 8f, py - ry * 8f
        )
    }

    private fun lockShape(c: Canvas, cx: Float, cy: Float, k: Float) {
        c.drawRoundRect(
            RectF(cx - 11f * k, cy - 2f * k, cx + 11f * k, cy + 16f * k),
            4f * k, 4f * k, fillP
        )
        stroke.strokeWidth = 5f + 2f * k
        val p = Path()
        p.moveTo(cx - 7f * k, cy - 2f * k)
        p.lineTo(cx - 7f * k, cy - 8f * k)
        p.arcTo(RectF(cx - 7f * k, cy - 15f * k, cx + 7f * k, cy - 1f * k), 180f, 180f)
        p.lineTo(cx + 7f * k, cy - 2f * k)
        c.drawPath(p, stroke)
    }

    private fun bell(c: Canvas) {
        val p = Path()
        p.moveTo(50f, 26f)
        p.cubicTo(38f, 26f, 34f, 37f, 34f, 48f)
        p.lineTo(34f, 56f)
        p.lineTo(27f, 65f)
        p.lineTo(73f, 65f)
        p.lineTo(66f, 56f)
        p.lineTo(66f, 48f)
        p.cubicTo(66f, 37f, 62f, 26f, 50f, 26f)
        p.close()
        c.drawPath(p, fillP)
        c.drawCircle(50f, 73f, 5.5f, fillP)
        c.drawCircle(50f, 22f, 4f, fillP)
    }

    fun draw(c: Canvas, kind: String, left: Float, top: Float, size: Float, color: Int) {
        stroke.color = color
        fillP.color = color
        stroke.strokeWidth = 6f
        c.save()
        c.translate(left, top)
        val s = size / 100f
        c.scale(s, s)
        when (kind) {
            "airplane" -> {
                c.save()
                c.rotate(45f, 50f, 50f)
                stroke.strokeWidth = 9f
                c.drawLine(50f, 26f, 50f, 72f, stroke)
                val w = Path()
                w.moveTo(50f, 46f); w.lineTo(76f, 60f); w.lineTo(76f, 66f)
                w.lineTo(50f, 58f); w.lineTo(24f, 66f); w.lineTo(24f, 60f); w.close()
                c.drawPath(w, fillP)
                val t = Path()
                t.moveTo(50f, 66f); t.lineTo(62f, 78f); t.lineTo(62f, 82f)
                t.lineTo(50f, 77f); t.lineTo(38f, 82f); t.lineTo(38f, 78f); t.close()
                c.drawPath(t, fillP)
                c.restore()
            }
            "cellular" -> {
                val xs = floatArrayOf(28f, 41f, 54f, 67f)
                val hs = floatArrayOf(14f, 26f, 38f, 50f)
                for (i in 0..3) {
                    c.drawRoundRect(RectF(xs[i], 72f - hs[i], xs[i] + 10f, 72f), 3f, 3f, fillP)
                }
            }
            "wifi" -> {
                stroke.strokeWidth = 6.5f
                for (r in floatArrayOf(14f, 28f, 42f)) {
                    c.drawArc(RectF(50f - r, 68f - r, 50f + r, 68f + r), 225f, 90f, false, stroke)
                }
                c.drawCircle(50f, 68f, 5.5f, fillP)
            }
            "bluetooth" -> {
                val p = Path()
                p.moveTo(34f, 64f); p.lineTo(66f, 36f); p.lineTo(50f, 22f)
                p.lineTo(50f, 78f); p.lineTo(66f, 64f); p.lineTo(34f, 36f)
                c.drawPath(p, stroke)
            }
            "hotspot" -> {
                c.drawCircle(50f, 50f, 6f, fillP)
                for (r in floatArrayOf(17f, 31f)) {
                    val rect = RectF(50f - r, 50f - r, 50f + r, 50f + r)
                    c.drawArc(rect, 135f, 90f, false, stroke)
                    c.drawArc(rect, -45f, 90f, false, stroke)
                }
            }
            "rotlock" -> {
                c.drawArc(RectF(16f, 16f, 84f, 84f), -60f, 300f, false, stroke)
                arrowHead(c, 50f, 50f, 34f, 240f)
                lockShape(c, 50f, 53f, 0.85f)
            }
            "bell" -> bell(c)
            "bellslash" -> {
                bell(c)
                stroke.strokeWidth = 7f
                c.drawLine(26f, 24f, 76f, 80f, stroke)
            }
            "moon" -> {
                val a = Path()
                a.addCircle(50f, 50f, 25f, Path.Direction.CW)
                val b = Path()
                b.addCircle(62f, 40f, 20f, Path.Direction.CW)
                a.op(b, Path.Op.DIFFERENCE)
                c.drawPath(a, fillP)
            }
            "torch" -> {
                val h = Path()
                h.moveTo(37f, 20f); h.lineTo(63f, 20f); h.lineTo(58f, 36f); h.lineTo(42f, 36f); h.close()
                c.drawPath(h, fillP)
                c.drawRoundRect(RectF(42f, 39f, 58f, 80f), 5f, 5f, fillP)
            }
            "timer" -> {
                c.drawCircle(50f, 56f, 22f, stroke)
                c.drawLine(50f, 56f, 60f, 43f, stroke)
                c.drawLine(44f, 22f, 56f, 22f, stroke)
                c.drawLine(50f, 22f, 50f, 32f, stroke)
            }
            "calc" -> {
                stroke.strokeWidth = 5f
                c.drawRoundRect(RectF(30f, 20f, 70f, 80f), 7f, 7f, stroke)
                c.drawRoundRect(RectF(37f, 27f, 63f, 41f), 3f, 3f, fillP)
                for (ix in 0..2) {
                    for (iy in 0..2) {
                        c.drawCircle(40f + ix * 10f, 51f + iy * 10f, 3.2f, fillP)
                    }
                }
            }
            "camera" -> {
                stroke.strokeWidth = 5.5f
                c.drawRoundRect(RectF(22f, 34f, 78f, 74f), 9f, 9f, stroke)
                val p = Path()
                p.moveTo(38f, 34f); p.lineTo(43f, 26f); p.lineTo(57f, 26f); p.lineTo(62f, 34f)
                c.drawPath(p, stroke)
                c.drawCircle(50f, 54f, 11f, stroke)
            }
            "shot" -> {
                val a = 26f
                val b = 74f
                val l = 13f
                val p = Path()
                for (sx in floatArrayOf(a, b)) {
                    for (sy in floatArrayOf(a, b)) {
                        val dx = if (sx == a) l else -l
                        val dy = if (sy == a) l else -l
                        p.moveTo(sx, sy + dy)
                        p.lineTo(sx, sy)
                        p.lineTo(sx + dx, sy)
                    }
                }
                c.drawPath(p, stroke)
                c.drawRoundRect(RectF(40f, 40f, 60f, 60f), 4f, 4f, stroke)
            }
            "lock" -> lockShape(c, 50f, 50f, 1.5f)
            "gear" -> {
                stroke.strokeWidth = 7f
                c.drawCircle(50f, 50f, 16f, stroke)
                for (i in 0 until 8) {
                    c.save()
                    c.rotate(i * 45f, 50f, 50f)
                    c.drawLine(50f, 22f, 50f, 31f, stroke)
                    c.restore()
                }
            }
            "globe" -> {
                stroke.strokeWidth = 5f
                c.drawCircle(50f, 50f, 27f, stroke)
                c.drawOval(RectF(38f, 23f, 62f, 77f), stroke)
                c.drawLine(23f, 50f, 77f, 50f, stroke)
            }
            "sun" -> {
                c.drawCircle(50f, 50f, 12f, fillP)
                for (i in 0 until 8) {
                    c.save()
                    c.rotate(i * 45f, 50f, 50f)
                    c.drawLine(50f, 16f, 50f, 26f, stroke)
                    c.restore()
                }
            }
            "speaker" -> {
                val p = Path()
                p.moveTo(20f, 42f); p.lineTo(33f, 42f); p.lineTo(49f, 28f)
                p.lineTo(49f, 72f); p.lineTo(33f, 58f); p.lineTo(20f, 58f); p.close()
                c.drawPath(p, fillP)
                for (r in floatArrayOf(14f, 26f)) {
                    c.drawArc(RectF(49f - r, 50f - r, 49f + r, 50f + r), -45f, 90f, false, stroke)
                }
            }
            "prev" -> {
                tri(c, 74f, 32f, 74f, 68f, 50f, 50f)
                tri(c, 50f, 32f, 50f, 68f, 26f, 50f)
            }
            "next" -> {
                tri(c, 26f, 32f, 26f, 68f, 50f, 50f)
                tri(c, 50f, 32f, 50f, 68f, 74f, 50f)
            }
            "play" -> tri(c, 34f, 28f, 34f, 72f, 74f, 50f)
            else -> {}
        }
        c.restore()
    }
}

class GlyphView(ctx: Context, private val kind: String, private val color: Int) : View(ctx) {
    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        Glyphs.draw(canvas, kind, (width - s) / 2f, (height - s) / 2f, s, color)
    }
}

class IconButton(
    ctx: Context,
    kindInit: String,
    private val activeColor: Int,
    private val lightActive: Boolean
) : View(ctx) {

    var kind: String = kindInit
        set(v) {
            field = v
            invalidate()
        }

    var on: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(70, 255, 255, 255)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val fg: Int
        if (on) {
            if (lightActive) {
                bg.color = Color.WHITE
                fg = activeColor
            } else {
                bg.color = activeColor
                fg = Color.WHITE
            }
        } else {
            bg.color = Color.argb(110, 110, 110, 118)
            fg = Color.WHITE
        }
        val r = minOf(w, h) / 2f
        c.drawCircle(w / 2f, h / 2f, r, bg)
        c.drawCircle(w / 2f, h / 2f, r - 1f, rim)
        val gs = minOf(w, h) * 0.62f
        Glyphs.draw(c, kind, (w - gs) / 2f, (h - gs) / 2f, gs, fg)
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        val s = if (pressed) 0.9f else 1f
        animate().scaleX(s).scaleY(s).setDuration(90).start()
    }
}

class VSlider(
    ctx: Context,
    private val kind: String,
    var value: Float,
    private val onChange: (Float) -> Unit
) : View(ctx) {

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x66FFFFFF
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = w / 2.3f
        val rect = RectF(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(rect, track)
        canvas.drawRect(0f, h * (1f - value), w, h, fill)
        canvas.restore()
        canvas.drawRoundRect(rect, r, r, edge)
        val gs = w * 0.5f
        val glyphColor = if (value > 0.16f) Color.argb(230, 90, 90, 96) else Color.WHITE
        Glyphs.draw(canvas, kind, (w - gs) / 2f, h - gs - w * 0.18f, gs, glyphColor)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                value = (1f - e.y / height).coerceIn(0f, 1f)
                onChange(value)
                invalidate()
            }
        }
        return true
    }
}

// ====================== The service ======================

class ControlCenterService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private lateinit var cam: CameraManager
    private lateinit var audio: AudioManager
    private var trigger: View? = null
    private var panel: View? = null
    private var grid: View? = null
    private var expanded: View? = null
    private var torchOn = false
    private var askedWrite = false
    private var cell = 0
    private var gap = 0
    private var margin = 0
    private var topPad = 0
    private val refreshers = mutableListOf<() -> Unit>()

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchOn = enabled
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        cam = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            cam.registerTorchCallback(torchCb, null)
        } catch (_: Exception) {
        }
        addTrigger()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            cam.unregisterTorchCallback(torchCb)
        } catch (_: Exception) {
        }
        trigger?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        trigger = null
        panel = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun statusBarH(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) resources.getDimensionPixelSize(id) else 0
        return maxOf(h, dp(32))
    }

    // ---------- Edge trigger: swipe down from top-right ----------

    private fun addTrigger() {
        val v = View(this)
        var startY = 0f
        var fired = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = e.rawY
                    fired = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!fired && e.rawY - startY > dp(20)) {
                        fired = true
                        showPanel()
                    }
                }
            }
            true
        }
        val w = (resources.displayMetrics.widthPixels * 0.55f).toInt()
        val lp = WindowManager.LayoutParams(
            w,
            statusBarH(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.END
        wm.addView(v, lp)
        trigger = v
    }

    // ---------- Show / hide ----------

    private fun showPanel() {
        if (panel != null) return
        askedWrite = false
        val v = buildPanel()
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 31) lp.blurBehindRadius = 60
        wm.addView(v, lp)
        panel = v
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(180).start()
        if (Build.VERSION.SDK_INT >= 31) {
            Handler(Looper.getMainLooper()).postDelayed({
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            }, 120)
        }
    }

    private fun hidePanel() {
        val v = panel ?: return
        panel = null
        grid = null
        expanded = null
        v.animate().alpha(0f).setDuration(140).withEndAction {
            try {
                wm.removeView(v)
            } catch (_: Exception) {
            }
        }.start()
    }

    // ---------- Building blocks ----------

    private fun glass(
        radius: Int,
        top: Int = 0x55FFFFFF,
        bottom: Int = 0x22FFFFFF
    ): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x66FFFFFF)
        }

    private fun place(parent: FrameLayout, v: View, col: Int, row: Int, cw: Int = 1, rh: Int = 1) {
        val w = cell * cw + gap * (cw - 1)
        val h = cell * rh + gap * (rh - 1)
        val lp = FrameLayout.LayoutParams(w, h)
        lp.leftMargin = margin + col * (cell + gap)
        lp.topMargin = topPad + row * (cell + gap)
        parent.addView(v, lp)
    }

    private fun circle(
        kind: String,
        color: String,
        light: Boolean,
        isOn: () -> Boolean,
        onTap: () -> Unit,
        onLong: (() -> Unit)? = null
    ): IconButton {
        val btn = IconButton(this, kind, Color.parseColor(color), light)
        btn.isClickable = true
        val paint = { btn.on = isOn() }
        paint()
        refreshers.add(paint)
        btn.setOnClickListener {
            onTap()
            btn.postDelayed({ refreshers.forEach { r -> r() } }, 600)
            btn.postDelayed({ refreshers.forEach { r -> r() } }, 1600)
        }
        if (onLong != null) {
            btn.setOnLongClickListener {
                onLong()
                true
            }
        }
        return btn
    }

    private fun pill(kind: String, label: String, isOn: () -> Boolean, onTap: () -> Unit): View {
        val bg = glass(40)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.background = bg
        box.setPadding(dp(18), 0, dp(18), 0)
        box.isClickable = true
        val icon = GlyphView(this, kind, Color.WHITE)
        val name = TextView(this)
        name.text = label
        name.textSize = 15f
        name.setTextColor(Color.WHITE)
        name.typeface = Typeface.DEFAULT_BOLD
        name.setPadding(dp(10), 0, 0, 0)
        box.addView(icon, LinearLayout.LayoutParams(dp(30), dp(30)))
        box.addView(name)
        val paint = {
            if (isOn()) {
                bg.setColors(intArrayOf(Color.parseColor("#7C7AF0"), Color.parseColor("#5E5CE6")))
            } else {
                bg.setColors(intArrayOf(0x55FFFFFF, 0x22FFFFFF))
            }
        }
        paint()
        refreshers.add(paint)
        box.setOnClickListener {
            onTap()
            box.postDelayed({ refreshers.forEach { r -> r() } }, 600)
        }
        return box
    }

    // ---------- Main panel ----------

    private fun buildPanel(): View {
        refreshers.clear()
        expanded = null
        margin = dp(22)
        gap = dp(14)
        topPad = dp(56)
        cell = (resources.displayMetrics.widthPixels - 2 * margin - 3 * gap) / 4

        val root = FrameLayout(this)
        root.setBackgroundColor(0x66000000)

        var downY = 0f
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = e.rawY
                MotionEvent.ACTION_UP -> {
                    val dy = downY - e.rawY
                    if (dy > dp(60)) {
                        hidePanel()
                    } else if (abs(dy) < dp(10)) {
                        if (expanded != null) collapse() else hidePanel()
                    }
                }
            }
            true
        }

        val g = FrameLayout(this)
        grid = g
        root.addView(
            g,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        // --- Connectivity module (2x2) ---
        val modW = cell * 2 + gap
        val d = (modW - dp(28) - dp(10)) / 2
        val conn = LinearLayout(this)
        conn.orientation = LinearLayout.VERTICAL
        conn.gravity = Gravity.CENTER
        conn.background = glass(32)
        conn.isLongClickable = true
        conn.setOnLongClickListener {
            showInternetSheet()
            true
        }

        val bAir = circle("airplane", "#FF9F0A", false, { airplaneOn() },
            { nav(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }, { showInternetSheet() })
        val bData = circle("cellular", "#30D158", false, { mobileDataOn() },
            { nav(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }, { showInternetSheet() })
        val bWifi = circle("wifi", "#0A84FF", false, { wifiOn() },
            { toggleWifi() }, { showInternetSheet() })
        val bBt = circle("bluetooth", "#0A84FF", false, { btOn() },
            { toggleBt() }, { showInternetSheet() })

        val r1 = LinearLayout(this)
        r1.orientation = LinearLayout.HORIZONTAL
        val r2 = LinearLayout(this)
        r2.orientation = LinearLayout.HORIZONTAL
        for (v in listOf(bAir, bData)) {
            r1.addView(v, LinearLayout.LayoutParams(d, d).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        for (v in listOf(bWifi, bBt)) {
            r2.addView(v, LinearLayout.LayoutParams(d, d).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        conn.addView(r1)
        conn.addView(r2)
        place(g, conn, 0, 0, 2, 2)

        // --- Media module (2x2) ---
        val mediaCard = LinearLayout(this)
        mediaCard.orientation = LinearLayout.VERTICAL
        mediaCard.background = glass(32)
        mediaCard.setPadding(dp(16), dp(14), dp(16), dp(10))
        val t1 = TextView(this)
        t1.text = "Media"
        t1.setTextColor(Color.WHITE)
        t1.textSize = 15f
        t1.typeface = Typeface.DEFAULT_BOLD
        val t2 = TextView(this)
        t2.text = "Controls any player"
        t2.setTextColor(Color.argb(180, 255, 255, 255))
        t2.textSize = 12f
        mediaCard.addView(t1)
        mediaCard.addView(t2)
        mediaCard.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val mrow = LinearLayout(this)
        mrow.orientation = LinearLayout.HORIZONTAL
        val keys = listOf(
            "prev" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "play" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            "next" to KeyEvent.KEYCODE_MEDIA_NEXT
        )
        for (k in keys) {
            val b = GlyphView(this, k.first, Color.WHITE)
            b.isClickable = true
            b.setOnClickListener { media(k.second) }
            mrow.addView(b, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        mediaCard.addView(mrow)
        place(g, mediaCard, 2, 0, 2, 2)

        // --- Row 3: rotation lock + ringer, sliders ---
        place(g, circle("rotlock", "#FF453A", true, { rotationLocked() }, { toggleRotate() }), 0, 2)

        val ringer = circle("bell", "#FF453A", true, { ringerSilent() }, { toggleRinger() })
        ringer.kind = if (ringerSilent()) "bellslash" else "bell"
        refreshers.add { ringer.kind = if (ringerSilent()) "bellslash" else "bell" }
        place(g, ringer, 1, 2)

        val curBright = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        place(g, VSlider(this, "sun", curBright / 255f) { v -> setBrightness((v * 255).toInt()) }, 2, 2, 1, 2)

        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        place(g, VSlider(this, "speaker", curVol.toFloat() / maxVol) { v ->
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol + 0.5f).toInt(), 0)
            } catch (_: Exception) {
            }
        }, 3, 2, 1, 2)

        // --- Row 4: Focus ---
        place(g, pill("moon", "Focus", { dndOn() }, { toggleDnd() }), 0, 3, 2, 1)

        // --- Row 5 ---
        place(g, circle("torch", "#3A3A3C", true, { torchOn }, { toggleTorch() }), 0, 4)
        place(g, circle("timer", "#8E8E93", false, { false }, { openTimer() }), 1, 4)
        place(g, circle("calc", "#8E8E93", false, { false }, { openCalc() }), 2, 4)
        place(g, circle("camera", "#8E8E93", false, { false },
            { nav(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }), 3, 4)

        // --- Row 6: Android equivalents ---
        place(g, circle("shot", "#8E8E93", false, { false }, { global(GLOBAL_ACTION_TAKE_SCREENSHOT) }), 0, 5)
        place(g, circle("lock", "#8E8E93", false, { false }, { global(GLOBAL_ACTION_LOCK_SCREEN) }), 1, 5)
        place(g, circle("bell", "#8E8E93", false, { false }, { global(GLOBAL_ACTION_NOTIFICATIONS) }), 2, 5)
        place(g, circle("gear", "#8E8E93", false, { false }, { nav(Intent(Settings.ACTION_SETTINGS)) }), 3, 5)

        return root
    }

    // ---------- iOS style expanded Internet card ----------

    private fun bigItem(
        kind: String,
        label: String,
        color: String,
        isOn: () -> Boolean,
        onTap: () -> Unit
    ): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        val dia = (cell * 0.82f).toInt()
        col.addView(circle(kind, color, false, isOn, onTap), LinearLayout.LayoutParams(dia, dia))
        val name = TextView(this)
        name.text = label
        name.setTextColor(Color.WHITE)
        name.textSize = 12f
        name.gravity = Gravity.CENTER
        name.setPadding(0, dp(6), 0, 0)
        val st = TextView(this)
        st.textSize = 11f
        st.gravity = Gravity.CENTER
        st.setTextColor(Color.argb(170, 255, 255, 255))
        val upd = { st.text = if (isOn()) "On" else "Off" }
        upd()
        refreshers.add(upd)
        col.addView(name)
        col.addView(st)
        return col
    }

    private fun showInternetSheet() {
        val root = panel as? FrameLayout ?: return
        if (expanded != null) return

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = glass(36, Color.argb(200, 50, 50, 56), Color.argb(190, 36, 36, 42))
        card.setPadding(dp(12), dp(18), dp(12), dp(18))
        card.isClickable = true

        val title = TextView(this)
        title.text = "Connectivity"
        title.setTextColor(Color.WHITE)
        title.textSize = 16f
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        title.setPadding(0, 0, 0, dp(14))
        card.addView(title)

        val items1 = listOf(
            bigItem("airplane", "Airplane", "#FF9F0A", { airplaneOn() },
                { nav(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }),
            bigItem("cellular", "Mobile Data", "#30D158", { mobileDataOn() },
                { nav(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }),
            bigItem("wifi", "Wi-Fi", "#0A84FF", { wifiOn() }, { toggleWifi() })
        )
        val items2 = listOf(
            bigItem("bluetooth", "Bluetooth", "#0A84FF", { btOn() }, { toggleBt() }),
            bigItem("hotspot", "Hotspot", "#30D158", { false }, { openHotspot() }),
            bigItem("globe", "Network", "#8E8E93", { false },
                { nav(Intent(Settings.ACTION_WIRELESS_SETTINGS)) })
        )
        for (items in listOf(items1, items2)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(0, dp(6), 0, dp(6))
            for (it2 in items) {
                row.addView(it2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            card.addView(row)
        }

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(margin, topPad, margin, 0)
        root.addView(card, lp)
        expanded = card
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(150).start()
        grid?.animate()?.alpha(0.12f)?.setDuration(150)?.start()
    }

    private fun collapse() {
        val e = expanded ?: return
        expanded = null
        (panel as? FrameLayout)?.removeView(e)
        grid?.animate()?.alpha(1f)?.setDuration(150)?.start()
    }

    // ---------- State readers ----------

    private fun wifiOn(): Boolean = try {
        (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
    } catch (_: Exception) {
        false
    }

    private fun btAdapter(): BluetoothAdapter? = try {
        BluetoothAdapter.getDefaultAdapter()
    } catch (_: Exception) {
        null
    }

    private fun btOn(): Boolean = try {
        btAdapter()?.isEnabled == true
    } catch (_: Exception) {
        false
    }

    private fun airplaneOn(): Boolean = try {
        Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    } catch (_: Exception) {
        false
    }

    private fun mobileDataOn(): Boolean = try {
        Settings.Global.getInt(contentResolver, "mobile_data", 1) == 1
    } catch (_: Exception) {
        false
    }

    private fun rotationLocked(): Boolean = try {
        Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
    } catch (_: Exception) {
        false
    }

    private fun ringerSilent(): Boolean = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL

    private fun nm(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun dndOn(): Boolean = try {
        val f = nm().currentInterruptionFilter
        f != NotificationManager.INTERRUPTION_FILTER_ALL &&
            f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    } catch (_: Exception) {
        false
    }

    // ---------- Actions ----------

    private fun nav(intent: Intent) {
        hidePanel()
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    private fun global(action: Int) {
        hidePanel()
        Handler(Looper.getMainLooper()).postDelayed({ performGlobalAction(action) }, 350)
    }

    private fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun toggleWifi() {
        try {
            val w = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ok = w.setWifiEnabled(!w.isWifiEnabled)
            if (!ok) nav(Intent("android.settings.panel.action.INTERNET_CONNECTIVITY"))
        } catch (_: Exception) {
            nav(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
    }

    private fun toggleBt() {
        try {
            val a = btAdapter()
            if (a == null) {
                nav(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                return
            }
            @Suppress("DEPRECATION")
            val ok = if (a.isEnabled) a.disable() else a.enable()
            if (!ok) nav(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: Exception) {
            nav(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    private fun openHotspot() {
        hidePanel()
        try {
            startActivity(
                Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    private fun openTimer() = nav(Intent(AlarmClock.ACTION_SHOW_TIMERS))

    private fun openCalc() =
        nav(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))

    private fun toggleDnd() {
        try {
            val n = nm()
            if (!n.isNotificationPolicyAccessGranted) {
                nav(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                return
            }
            n.setInterruptionFilter(
                if (dndOn()) NotificationManager.INTERRUPTION_FILTER_ALL
                else NotificationManager.INTERRUPTION_FILTER_PRIORITY
            )
        } catch (_: Exception) {
        }
    }

    private fun toggleRinger() {
        try {
            audio.ringerMode =
                if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE
                else AudioManager.RINGER_MODE_NORMAL
        } catch (_: Exception) {
        }
    }

    private fun toggleTorch() {
        try {
            val id = cam.cameraIdList.firstOrNull {
                cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (id != null) {
                torchOn = !torchOn
                cam.setTorchMode(id, torchOn)
            }
        } catch (_: Exception) {
        }
    }

    private fun ensureWrite(): Boolean {
        if (Settings.System.canWrite(this)) return true
        if (!askedWrite) {
            askedWrite = true
            hidePanel()
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun toggleRotate() {
        if (!ensureWrite()) return
        val cur = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
        Settings.System.putInt(
            contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            if (cur == 1) 0 else 1
        )
    }

    private fun setBrightness(p: Int) {
        if (!ensureWrite()) return
        Settings.System.putInt(
            contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, p.coerceAtLeast(5))
    }
}
