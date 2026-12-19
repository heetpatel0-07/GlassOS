package com.vk.glassos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class Item(val id: String, var w: Int, var h: Int)

class Slot(val item: Item, val col: Int, val row: Int)

class Ctl(
    val id: String,
    val label: String,
    val kind: String,
    val color: String,
    val light: Boolean,
    val sizes: List<Pair<Int, Int>>,
    val isOn: () -> Boolean,
    val onTap: () -> Unit
)

class ControlCenterService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var cam: CameraManager
    private lateinit var audio: AudioManager
    private var trigger: View? = null
    private var panel: FrameLayout? = null
    private var grid: FrameLayout? = null
    private var scroll: ScrollView? = null
    private var topBar: View? = null
    private var expanded: View? = null
    private var editing = false
    private var torchOn = false
    private var askedWrite = false
    private var downY = 0f
    private var cell = 0
    private var gap = 0
    private var margin = 0
    private var topPad = 0
    private val refreshers = mutableListOf<() -> Unit>()
    private var layout = mutableListOf<Item>()
    private var lastSlots: List<Slot> = emptyList()
    private var ctls: Map<String, Ctl> = emptyMap()

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchOn = enabled
        }
    }

    private val closeRcv = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            hidePanel()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        cam = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            cam.registerTorchCallback(torchCb, null)
        } catch (_: Exception) {
        }
        try {
            registerReceiver(closeRcv, IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        } catch (_: Exception) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        addTrigger()
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            cam.unregisterTorchCallback(torchCb)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(closeRcv)
        } catch (_: Exception) {
        }
        trigger?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        trigger = null
        panel = null
        CCState.open = false
        super.onDestroy()
    }

    private fun startFg() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.createNotificationChannel(
            NotificationChannel("glassos_cc", "Glass OS", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, "glassos_cc")
            .setContentTitle("Glass OS Control Center")
            .setContentText("Swipe down just below the status bar, top right")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(true)
            .build()
        startForeground(1, n)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun statusBarH(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) resources.getDimensionPixelSize(id) else 0
        return maxOf(h, dp(28))
    }

    // ---------- Edge trigger (below the status bar, top right) ----------

    private fun addTrigger() {
        if (trigger != null) return
        if (!Settings.canDrawOverlays(this)) return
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
                    if (!fired && e.rawY - startY > dp(18)) {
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
            dp(30),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.END
        lp.y = statusBarH()
        try {
            wm.addView(v, lp)
            trigger = v
        } catch (_: Exception) {
        }
    }

    // ---------- Show / hide ----------

    private fun showPanel() {
        if (panel != null) return
        askedWrite = false
        editing = false
        val v = buildPanel()
        var blurOk = false
        if (Build.VERSION.SDK_INT >= 31) {
            blurOk = try {
                wm.isCrossWindowBlurEnabled
            } catch (_: Exception) {
                false
            }
        }
        v.setBackgroundColor(if (blurOk) Color.argb(70, 0, 0, 0) else Color.argb(150, 0, 0, 0))
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (blurOk) flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        if (blurOk && Build.VERSION.SDK_INT >= 31) lp.blurBehindRadius = 90
        try {
            wm.addView(v, lp)
        } catch (_: Exception) {
            return
        }
        panel = v
        CCState.open = true
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(180).start()
    }

    private fun hidePanel() {
        val v = panel ?: return
        panel = null
        grid = null
        scroll = null
        topBar = null
        expanded = null
        editing = false
        CCState.open = false
        v.animate().alpha(0f).setDuration(140).withEndAction {
            try {
                wm.removeView(v)
            } catch (_: Exception) {
            }
        }.start()
    }

    // ---------- Visual helpers ----------

    private fun glass(
        radius: Int,
        top: Int = 0x55FFFFFF,
        bottom: Int = 0x22FFFFFF
    ): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x66FFFFFF)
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

    private fun pill(
        kind: String,
        label: String,
        color: String,
        light: Boolean,
        isOn: () -> Boolean,
        onTap: () -> Unit
    ): View {
        val accent = Color.parseColor(color)
        val bg = glass(40)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.background = bg
        box.setPadding(dp(16), 0, dp(16), 0)
        box.isClickable = true
        val icon = GlyphView(this, kind, Color.WHITE)
        val name = TextView(this)
        name.text = label
        name.textSize = 15f
        name.maxLines = 1
        name.typeface = Typeface.DEFAULT_BOLD
        name.setPadding(dp(10), 0, 0, 0)
        box.addView(icon, LinearLayout.LayoutParams(dp(30), dp(30)))
        box.addView(name)
        val paint = {
            val on = isOn()
            if (on && light) {
                bg.setColors(intArrayOf(Color.WHITE, Color.WHITE))
                icon.color = accent
                name.setTextColor(accent)
            } else if (on) {
                bg.setColors(intArrayOf(accent, accent))
                icon.color = Color.WHITE
                name.setTextColor(Color.WHITE)
            } else {
                bg.setColors(intArrayOf(0x55FFFFFF, 0x22FFFFFF))
                icon.color = Color.WHITE
                name.setTextColor(Color.WHITE)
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

    // ---------- Control registry ----------

    private fun buildCtls(): Map<String, Ctl> {
        val m = LinkedHashMap<String, Ctl>()
        val flex = listOf(1 to 1, 2 to 1)
        val fixed = listOf(1 to 1)
        fun add(
            id: String, label: String, kind: String, color: String, light: Boolean,
            sizes: List<Pair<Int, Int>>, isOn: () -> Boolean, onTap: () -> Unit
        ) {
            m[id] = Ctl(id, label, kind, color, light, sizes, isOn, onTap)
        }
        add("rotlock", "Rotation Lock", "rotlock", "#FF453A", true, fixed,
            { rotationLocked() }, { toggleRotate() })
        add("ringer", "Silent Mode", "bell", "#FF453A", true, fixed,
            { ringerSilent() }, { toggleRinger() })
        add("focus", "Focus", "moon", "#5E5CE6", false, listOf(2 to 1, 1 to 1),
            { dndOn() }, { toggleDnd() })
        add("torch", "Flashlight", "torch", "#3A3A3C", true, flex,
            { torchOn }, { toggleTorch() })
        add("timer", "Timer", "timer", "#8E8E93", false, flex,
            { false }, { nav(Intent(AlarmClock.ACTION_SHOW_TIMERS)) })
        add("calc", "Calculator", "calc", "#8E8E93", false, flex,
            { false }, { nav(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)) })
        add("camera", "Camera", "camera", "#8E8E93", false, flex,
            { false }, { nav(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) })
        add("alarm", "Alarm", "alarm", "#FF9F0A", false, flex,
            { false }, { nav(Intent(AlarmClock.ACTION_SHOW_ALARMS)) })
        add("notif", "Notifications", "bell", "#8E8E93", false, flex,
            { false }, { expandShade() })
        add("settings", "Settings", "gear", "#8E8E93", false, flex,
            { false }, { nav(Intent(Settings.ACTION_SETTINGS)) })
        add("battery", "Low Power", "battery", "#FFD60A", false, flex,
            { powerSave() }, { nav(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) })
        add("display", "Display", "sun", "#8E8E93", false, flex,
            { false }, { nav(Intent(Settings.ACTION_DISPLAY_SETTINGS)) })
        add("cast", "Screen Cast", "shot", "#8E8E93", false, flex,
            { false }, { nav(Intent(Settings.ACTION_CAST_SETTINGS)) })
        add("nfc", "NFC", "hotspot", "#8E8E93", false, flex,
            { false }, { nav(Intent(Settings.ACTION_NFC_SETTINGS)) })
        add("hotspot", "Hotspot", "hotspot", "#30D158", false, flex,
            { false }, { openHotspot() })
        add("network", "Network", "globe", "#8E8E93", false, flex,
            { false }, { nav(Intent(Settings.ACTION_WIRELESS_SETTINGS)) })
        return m
    }

    private fun sizesFor(id: String): List<Pair<Int, Int>> = when (id) {
        "conn", "media" -> listOf(2 to 2)
        "bright", "vol" -> listOf(1 to 2)
        else -> ctls[id]?.sizes ?: listOf(1 to 1)
    }

    private fun labelOf(id: String): String = when (id) {
        "conn" -> "Connectivity"
        "media" -> "Media"
        "bright" -> "Brightness"
        "vol" -> "Volume"
        else -> ctls[id]?.label ?: id
    }

    private fun kindOf(id: String): String = when (id) {
        "conn" -> "wifi"
        "media" -> "play"
        "bright" -> "sun"
        "vol" -> "speaker"
        else -> ctls[id]?.kind ?: "gear"
    }

    private fun allIds(): List<String> = listOf("conn", "media", "bright", "vol") + ctls.keys

    // ---------- Layout persistence ----------

    private fun prefs() = getSharedPreferences("glassos_cc", Context.MODE_PRIVATE)

    private val defaultRaw =
        "conn:2x2,media:2x2,rotlock:1x1,ringer:1x1,bright:1x2,vol:1x2,focus:2x1,torch:1x1,timer:1x1,calc:1x1,camera:1x1"

    private fun parseLayout(raw: String): MutableList<Item> {
        val out = mutableListOf<Item>()
        val known = allIds()
        for (part in raw.split(",")) {
            val a = part.split(":")
            if (a.size != 2) continue
            val id = a[0]
            if (!known.contains(id)) continue
            val wh = a[1].split("x")
            if (wh.size != 2) continue
            var w = wh[0].toIntOrNull() ?: continue
            var h = wh[1].toIntOrNull() ?: continue
            val sizes = sizesFor(id)
            if (sizes.none { it.first == w && it.second == h }) {
                w = sizes[0].first
                h = sizes[0].second
            }
            out.add(Item(id, w, h))
        }
        return out
    }

    private fun loadLayout(): MutableList<Item> {
        val raw = prefs().getString("layout", null) ?: defaultRaw
        val l = parseLayout(raw)
        return if (l.isEmpty()) parseLayout(defaultRaw) else l
    }

    private fun saveLayout() {
        val raw = layout.joinToString(",") { "${it.id}:${it.w}x${it.h}" }
        prefs().edit().putString("layout", raw).apply()
    }

    private fun pack(items: List<Item>): List<Slot> {
        val occ = ArrayList<BooleanArray>()
        val out = ArrayList<Slot>()
        for (item in items) {
            var placed = false
            var r = 0
            while (!placed) {
                while (occ.size < r + item.h) occ.add(BooleanArray(4))
                var c = 0
                while (c + item.w <= 4 && !placed) {
                    var ok = true
                    for (rr in r until r + item.h) {
                        for (cc in c until c + item.w) {
                            if (occ[rr][cc]) ok = false
                        }
                    }
                    if (ok) {
                        for (rr in r until r + item.h) {
                            for (cc in c until c + item.w) occ[rr][cc] = true
                        }
                        out.add(Slot(item, c, r))
                        placed = true
                    }
                    c++
                }
                r++
            }
        }
        return out
    }

    // ---------- Panel ----------

    private fun buildPanel(): FrameLayout {
        refreshers.clear()
        expanded = null
        margin = dp(22)
        gap = dp(14)
        topPad = statusBarH() + dp(54)
        cell = (resources.displayMetrics.widthPixels - 2 * margin - 3 * gap) / 4
        ctls = buildCtls()
        layout = loadLayout()

        val root = FrameLayout(this)
        root.setOnTouchListener { _, e ->
            onBackdropTouch(e)
            true
        }

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.overScrollMode = View.OVER_SCROLL_NEVER
        sv.setOnTouchListener { _, e ->
            onBackdropTouch(e)
            false
        }
        val g = FrameLayout(this)
        g.clipChildren = false
        sv.addView(g, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(600)))
        root.addView(
            sv,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        grid = g
        scroll = sv
        buildGrid()
        buildTopBar(root)
        return root
    }

    private fun scrollable(): Boolean {
        val s = scroll ?: return false
        return s.canScrollVertically(1) || s.canScrollVertically(-1)
    }

    private fun onBackdropTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> downY = e.rawY
            MotionEvent.ACTION_UP -> {
                val dy = downY - e.rawY
                if (dy > dp(60) && !editing && expanded == null && !scrollable()) {
                    hidePanel()
                } else if (abs(dy) < dp(10)) {
                    when {
                        expanded != null -> collapse()
                        editing -> setEditing(false)
                        else -> hidePanel()
                    }
                }
            }
        }
    }

    private fun setEditing(on: Boolean) {
        editing = on
        if (on) collapse()
        buildGrid()
        panel?.let { buildTopBar(it) }
    }

    private fun buildTopBar(root: FrameLayout) {
        topBar?.let { root.removeView(it) }
        val bar = FrameLayout(this)
        if (editing) {
            val done = TextView(this)
            done.text = "Done"
            done.setTextColor(Color.WHITE)
            done.textSize = 15f
            done.typeface = Typeface.DEFAULT_BOLD
            done.gravity = Gravity.CENTER
            done.setPadding(dp(18), 0, dp(18), 0)
            done.background = glass(20)
            done.setOnClickListener { setEditing(false) }
            bar.addView(done, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38), Gravity.END))
        } else {
            val plus = IconButton(this, "plus", Color.parseColor("#636366"), false)
            plus.setOnClickListener { setEditing(true) }
            bar.addView(plus, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.START))
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
        lp.setMargins(margin, statusBarH() + dp(6), margin, 0)
        root.addView(bar, lp)
        topBar = bar
    }

    private fun buildGrid() {
        val g = grid ?: return
        refreshers.clear()
        g.removeAllViews()
        val slots = pack(layout)
        lastSlots = slots
        var rows = 0
        for (s in slots) rows = maxOf(rows, s.row + s.item.h)
        g.layoutParams.height = topPad + rows * (cell + gap) + dp(120)
        g.requestLayout()
        for (s in slots) addSlot(g, s)
        if (editing) addAddButton(g, rows)
    }

    private fun addSlot(g: FrameLayout, s: Slot) {
        val item = s.item
        val view = makeView(item) ?: return
        val w = cell * item.w + gap * (item.w - 1)
        val h = cell * item.h + gap * (item.h - 1)
        val holder = FrameLayout(this)
        holder.clipChildren = false
        holder.addView(view, FrameLayout.LayoutParams(w, h))
        if (editing) decorate(holder, s, w, h)
        val lp = FrameLayout.LayoutParams(w, h)
        lp.leftMargin = margin + s.col * (cell + gap)
        lp.topMargin = topPad + s.row * (cell + gap)
        g.addView(holder, lp)
    }

    private fun makeView(item: Item): View? = when (item.id) {
        "conn" -> makeConn()
        "media" -> makeMedia()
        "bright" -> makeBright()
        "vol" -> makeVol()
        else -> ctls[item.id]?.let { makeCtl(it, item.w, item.h) }
    }

    private fun makeCtl(c: Ctl, w: Int, h: Int): View {
        if (w == 1 && h == 1) {
            val b = circle(c.kind, c.color, c.light, c.isOn, c.onTap)
            if (c.id == "ringer") {
                b.kind = if (ringerSilent()) "bellslash" else "bell"
                refreshers.add { b.kind = if (ringerSilent()) "bellslash" else "bell" }
            }
            return b
        }
        return pill(c.kind, c.label, c.color, c.light, c.isOn, c.onTap)
    }

    private fun makeConn(): View {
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
        return conn
    }

    private fun makeMedia(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = glass(32)
        card.setPadding(dp(16), dp(14), dp(16), dp(10))
        val t1 = TextView(this)
        t1.text = "Media"
        t1.setTextColor(Color.WHITE)
        t1.textSize = 15f
        t1.typeface = Typeface.DEFAULT_BOLD
        val t2 = TextView(this)
        t2.text = "Controls any player"
        t2.setTextColor(Color.argb(180, 255, 255, 255))
        t2.textSize = 12f
        card.addView(t1)
        card.addView(t2)
        card.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val keys = listOf(
            "prev" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "play" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            "next" to KeyEvent.KEYCODE_MEDIA_NEXT
        )
        for (k in keys) {
            val b = GlyphView(this, k.first, Color.WHITE)
            b.isClickable = true
            b.setOnClickListener { media(k.second) }
            row.addView(b, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        card.addView(row)
        return card
    }

    private fun makeBright(): View {
        val cur = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        return VSlider(this, "sun", cur / 255f) { v -> setBrightness((v * 255).toInt()) }
    }

    private fun makeVol(): View {
        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        return VSlider(this, "speaker", curVol.toFloat() / maxVol) { v ->
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol + 0.5f).toInt(), 0)
            } catch (_: Exception) {
            }
        }
    }

    // ---------- Edit mode ----------

    private fun decorate(holder: FrameLayout, s: Slot, w: Int, h: Int) {
        val item = s.item
        val cover = View(this)
        cover.isClickable = true
        var sx = 0f
        var sy = 0f
        cover.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    holder.bringToFront()
                    holder.animate().scaleX(1.06f).scaleY(1.06f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    holder.translationX = e.rawX - sx
                    holder.translationY = e.rawY - sy
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    holder.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    dropItem(s, holder, w, h)
                }
            }
            true
        }
        holder.addView(cover, FrameLayout.LayoutParams(w, h))

        val minus = IconButton(this, "minus", Color.parseColor("#636366"), false)
        minus.on = true
        minus.setOnClickListener {
            layout.removeAll { it === item }
            saveLayout()
            buildGrid()
        }
        val mlp = FrameLayout.LayoutParams(dp(24), dp(24))
        mlp.leftMargin = -dp(8)
        mlp.topMargin = -dp(8)
        holder.addView(minus, mlp)

        val sizes = sizesFor(item.id)
        if (sizes.size > 1) {
            val handle = IconButton(this, "resize", Color.parseColor("#636366"), false)
            handle.on = true
            handle.setOnClickListener {
                val idx = sizes.indexOfFirst { it.first == item.w && it.second == item.h }
                val n = sizes[(idx + 1) % sizes.size]
                item.w = n.first
                item.h = n.second
                saveLayout()
                buildGrid()
            }
            val rlp = FrameLayout.LayoutParams(dp(24), dp(24))
            rlp.leftMargin = w - dp(24) + dp(6)
            rlp.topMargin = h - dp(24) + dp(6)
            holder.addView(handle, rlp)
        }
    }

    private fun dropItem(s: Slot, holder: FrameLayout, w: Int, h: Int) {
        val cx = margin + s.col * (cell + gap) + holder.translationX + w / 2f
        val cy = topPad + s.row * (cell + gap) + holder.translationY + h / 2f
        var found: Slot? = null
        for (o in lastSlots) {
            if (o.item === s.item) continue
            val l = margin + o.col * (cell + gap)
            val t = topPad + o.row * (cell + gap)
            val r = l + cell * o.item.w + gap * (o.item.w - 1)
            val b = t + cell * o.item.h + gap * (o.item.h - 1)
            if (cx >= l && cx <= r && cy >= t && cy <= b) found = o
        }
        val tgt = found
        if (tgt == null) {
            holder.animate().translationX(0f).translationY(0f).setDuration(150).start()
            return
        }
        val from = layout.indexOfFirst { it === s.item }
        val to = layout.indexOfFirst { it === tgt.item }
        if (from < 0 || to < 0) return
        val moved = layout.removeAt(from)
        layout.add(to, moved)
        saveLayout()
        buildGrid()
    }

    private fun addAddButton(g: FrameLayout, rows: Int) {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.HORIZONTAL
        b.gravity = Gravity.CENTER
        b.background = glass(24)
        b.isClickable = true
        b.addView(GlyphView(this, "plus", Color.WHITE), LinearLayout.LayoutParams(dp(26), dp(26)))
        val t = TextView(this)
        t.text = "Add a Control"
        t.setTextColor(Color.WHITE)
        t.textSize = 15f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(dp(8), 0, 0, 0)
        b.addView(t)
        b.setOnClickListener { showGallery() }
        val w = dp(220)
        val lp = FrameLayout.LayoutParams(w, dp(46))
        lp.leftMargin = (resources.displayMetrics.widthPixels - w) / 2
        lp.topMargin = topPad + rows * (cell + gap) + dp(6)
        g.addView(b, lp)
    }

    private fun addItem(id: String) {
        val sz = sizesFor(id)[0]
        layout.add(Item(id, sz.first, sz.second))
        saveLayout()
        collapse()
        buildGrid()
    }

    private fun showGallery() {
        val root = panel ?: return
        if (expanded != null) return
        val avail = allIds().filter { id -> layout.none { it.id == id } }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = glass(36, Color.argb(215, 50, 50, 56), Color.argb(205, 36, 36, 42))
        card.setPadding(dp(12), dp(18), dp(12), dp(18))
        card.isClickable = true

        val title = TextView(this)
        title.text = "Add a Control"
        title.setTextColor(Color.WHITE)
        title.textSize = 16f
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        title.setPadding(0, 0, 0, dp(12))
        card.addView(title)

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        if (avail.isEmpty()) {
            val none = TextView(this)
            none.text = "All controls are already added"
            none.setTextColor(Color.argb(180, 255, 255, 255))
            none.gravity = Gravity.CENTER
            list.addView(none)
        }
        val dia = (cell * 0.72f).toInt()
        for (rowIds in avail.chunked(3)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(0, dp(6), 0, dp(6))
            for (id in rowIds) {
                val tile = LinearLayout(this)
                tile.orientation = LinearLayout.VERTICAL
                tile.gravity = Gravity.CENTER
                val b = IconButton(this, kindOf(id), Color.parseColor("#636366"), false)
                b.setOnClickListener { addItem(id) }
                tile.addView(b, LinearLayout.LayoutParams(dia, dia))
                val tv = TextView(this)
                tv.text = labelOf(id)
                tv.setTextColor(Color.WHITE)
                tv.textSize = 11f
                tv.gravity = Gravity.CENTER
                tv.setPadding(0, dp(5), 0, 0)
                tile.addView(tv)
                row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            list.addView(row)
        }
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(list)
        card.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380)))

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

    // ---------- Expanded Internet card ----------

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
        val root = panel ?: return
        if (expanded != null) return

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = glass(36, Color.argb(215, 50, 50, 56), Color.argb(205, 36, 36, 42))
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
            for (v in items) {
                row.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
        panel?.removeView(e)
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

    private fun powerSave(): Boolean = try {
        (getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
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

    private fun expandShade() {
        hidePanel()
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                val sb = getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager")
                    .getMethod("expandNotificationsPanel")
                    .invoke(sb)
            } catch (_: Exception) {
            }
        }, 250)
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
