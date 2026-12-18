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

class VSlider(
    ctx: Context,
    private val emoji: String,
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
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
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
        txt.textSize = w * 0.38f
        canvas.drawText(emoji, w / 2f, h - w * 0.3f, txt)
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
                    if (!fired && e.rawY - startY > dp(30)) {
                        fired = true
                        showPanel()
                    }
                }
            }
            true
        }
        val w = resources.displayMetrics.widthPixels / 2
        val lp = WindowManager.LayoutParams(
            w,
            dp(20),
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
        emoji: String,
        color: String,
        isOn: () -> Boolean,
        onTap: () -> Unit,
        onLong: (() -> Unit)? = null
    ): TextView {
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        val tv = TextView(this)
        tv.text = emoji
        tv.textSize = 24f
        tv.gravity = Gravity.CENTER
        tv.background = bg
        tv.isClickable = true
        val paint = { bg.setColor(if (isOn()) Color.parseColor(color) else 0x66808080) }
        paint()
        refreshers.add(paint)
        tv.setOnClickListener {
            onTap()
            tv.postDelayed({ refreshers.forEach { r -> r() } }, 600)
            tv.postDelayed({ refreshers.forEach { r -> r() } }, 1600)
        }
        if (onLong != null) {
            tv.setOnLongClickListener {
                onLong()
                true
            }
        }
        return tv
    }

    private fun pill(emoji: String, label: String, isOn: () -> Boolean, onTap: () -> Unit): View {
        val bg = glass(40)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.background = bg
        box.setPadding(dp(18), 0, dp(18), 0)
        box.isClickable = true
        val icon = TextView(this)
        icon.text = emoji
        icon.textSize = 22f
        val name = TextView(this)
        name.text = label
        name.textSize = 15f
        name.setTextColor(Color.WHITE)
        name.typeface = Typeface.DEFAULT_BOLD
        name.setPadding(dp(12), 0, 0, 0)
        box.addView(icon)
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

        val bAir = circle("✈️", "#FF9F0A", { airplaneOn() },
            { nav(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }, { showInternetSheet() })
        val bData = circle("📶", "#30D158", { mobileDataOn() },
            { nav(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }, { showInternetSheet() })
        val bWifi = circle("🛜", "#0A84FF", { wifiOn() },
            { toggleWifi() }, { showInternetSheet() })
        val bBt = circle("🔵", "#0A84FF", { btOn() },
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
        val syms = listOf("⏮" to KeyEvent.KEYCODE_MEDIA_PREVIOUS, "⏯" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "⏭" to KeyEvent.KEYCODE_MEDIA_NEXT)
        for (s in syms) {
            val b = TextView(this)
            b.text = s.first
            b.textSize = 24f
            b.gravity = Gravity.CENTER
            b.setTextColor(Color.WHITE)
            b.isClickable = true
            b.setOnClickListener { media(s.second) }
            mrow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        mediaCard.addView(mrow)
        place(g, mediaCard, 2, 0, 2, 2)

        // --- Row 3: rotation lock + ringer, brightness + volume sliders ---
        place(g, circle("🔒", "#FF9F0A", { rotationLocked() }, { toggleRotate() }), 0, 2)
        place(g, circle("🔔", "#FF453A", { ringerSilent() }, { toggleRinger() }), 1, 2)

        val curBright = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        place(g, VSlider(this, "☀️", curBright / 255f) { v -> setBrightness((v * 255).toInt()) }, 2, 2, 1, 2)

        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        place(g, VSlider(this, "🔊", curVol.toFloat() / maxVol) { v ->
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol + 0.5f).toInt(), 0)
            } catch (_: Exception) {
            }
        }, 3, 2, 1, 2)

        // --- Row 4: Focus pill ---
        place(g, pill("🌙", "Focus", { dndOn() }, { toggleDnd() }), 0, 3, 2, 1)

        // --- Row 5: quick actions ---
        place(g, circle("🔦", "#FFD60A", { torchOn }, { toggleTorch() }), 0, 4)
        place(g, circle("⏱", "#8E8E93", { false }, { openTimer() }), 1, 4)
        place(g, circle("🧮", "#8E8E93", { false }, { openCalc() }), 2, 4)
        place(g, circle("📷", "#8E8E93", { false }, { nav(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }), 3, 4)

        // --- Row 6: Android equivalents ---
        place(g, circle("📸", "#8E8E93", { false }, { global(GLOBAL_ACTION_TAKE_SCREENSHOT) }), 0, 5)
        place(g, circle("🔐", "#8E8E93", { false }, { global(GLOBAL_ACTION_LOCK_SCREEN) }), 1, 5)
        place(g, circle("🔔", "#8E8E93", { false }, { global(GLOBAL_ACTION_NOTIFICATIONS) }), 2, 5)
        place(g, circle("⚙️", "#8E8E93", { false }, { nav(Intent(Settings.ACTION_SETTINGS)) }), 3, 5)

        return root
    }

    // ---------- iOS style expanded Internet card ----------

    private fun bigItem(
        emoji: String,
        label: String,
        color: String,
        isOn: () -> Boolean,
        onTap: () -> Unit
    ): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        val dia = (cell * 0.82f).toInt()
        col.addView(circle(emoji, color, isOn, onTap), LinearLayout.LayoutParams(dia, dia))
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
            bigItem("✈️", "Airplane", "#FF9F0A", { airplaneOn() }, { nav(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }),
            bigItem("📶", "Mobile Data", "#30D158", { mobileDataOn() }, { nav(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }),
            bigItem("🛜", "Wi-Fi", "#0A84FF", { wifiOn() }, { toggleWifi() })
        )
        val items2 = listOf(
            bigItem("🔵", "Bluetooth", "#0A84FF", { btOn() }, { toggleBt() }),
            bigItem("📡", "Hotspot", "#30D158", { false }, { openHotspot() }),
            bigItem("🌐", "Network", "#8E8E93", { false }, { nav(Intent(Settings.ACTION_WIRELESS_SETTINGS)) })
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
