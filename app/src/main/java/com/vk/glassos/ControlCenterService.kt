package com.vk.glassos

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import android.widget.SeekBar
import android.widget.TextView

class ControlCenterService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private lateinit var cam: CameraManager
    private lateinit var audio: AudioManager
    private var trigger: View? = null
    private var panel: View? = null
    private var torchOn = false
    private var askedWrite = false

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

    // ---------- Edge trigger (top right corner, swipe down) ----------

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

    // ---------- Panel show / hide ----------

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
        v.animate().alpha(0f).setDuration(140).withEndAction {
            try {
                wm.removeView(v)
            } catch (_: Exception) {
            }
        }.start()
    }

    // ---------- UI building ----------

    private fun glass(
        radius: Int,
        top: Int = 0x55FFFFFF,
        bottom: Int = 0x22FFFFFF
    ): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x66FFFFFF)
        }

    private fun tile(emoji: String, label: String, on: Boolean, action: () -> Boolean?): View {
        val bg = glass(22)
        fun paint(state: Boolean) {
            if (state) {
                bg.setColors(intArrayOf(Color.parseColor("#3B9BFF"), Color.parseColor("#0A84FF")))
            } else {
                bg.setColors(intArrayOf(0x55FFFFFF, 0x22FFFFFF))
            }
        }
        paint(on)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bg
            isClickable = true
        }
        box.addView(TextView(this).apply {
            text = emoji
            textSize = 24f
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        box.setOnClickListener {
            val r = action()
            if (r != null) paint(r)
        }
        return box
    }

    private fun row(vararg views: View): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        views.forEach { v ->
            r.addView(
                v,
                LinearLayout.LayoutParams(0, dp(82), 1f).apply {
                    setMargins(dp(5), dp(5), dp(5), dp(5))
                }
            )
        }
        return r
    }

    private fun slider(emoji: String, max: Int, value: Int, onChange: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glass(26)
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        row.addView(TextView(this).apply {
            text = emoji
            textSize = 20f
        })
        val sb = SeekBar(this).apply {
            this.max = max
            progress = value
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) onChange(p)
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        row.addView(sb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun buildPanel(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(0x55000000)
        root.setOnClickListener { hidePanel() }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(34, 0x66FFFFFF, 0x33FFFFFF)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
        }

        card.addView(
            row(
                tile("📶", "Internet", false) { nav(Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")) },
                tile("🔵", "Bluetooth", false) { nav(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                tile("✈️", "Airplane", false) { nav(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) },
                tile("🔦", "Torch", torchOn) { toggleTorch() }
            )
        )

        val rotateOn = try {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        } catch (_: Exception) {
            false
        }
        card.addView(
            row(
                tile("🔄", "Rotate", rotateOn) { toggleRotate() },
                tile("📸", "Screenshot", false) { global(GLOBAL_ACTION_TAKE_SCREENSHOT) },
                tile("🔒", "Lock", false) { global(GLOBAL_ACTION_LOCK_SCREEN) },
                tile("🔔", "Notifications", false) { global(GLOBAL_ACTION_NOTIFICATIONS) }
            )
        )

        val sliderMargin = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }

        val curBright = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        card.addView(slider("☀️", 255, curBright) { p -> setBrightness(p) }, sliderMargin)

        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        card.addView(slider("🔊", maxVol, curVol) { p ->
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0)
            } catch (_: Exception) {
            }
        }, sliderMargin)

        card.addView(
            row(
                tile("⏮", "Previous", false) { media(KeyEvent.KEYCODE_MEDIA_PREVIOUS); null },
                tile("⏯", "Play/Pause", false) { media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); null },
                tile("⏭", "Next", false) { media(KeyEvent.KEYCODE_MEDIA_NEXT); null },
                tile("⚙️", "Settings", false) { nav(Intent(Settings.ACTION_SETTINGS)) }
            )
        )

        root.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(12), dp(44), dp(12), 0) }
        )
        return root
    }

    // ---------- Actions ----------

    private fun nav(intent: Intent): Boolean? {
        hidePanel()
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        return null
    }

    private fun global(action: Int): Boolean? {
        hidePanel()
        Handler(Looper.getMainLooper()).postDelayed({ performGlobalAction(action) }, 350)
        return null
    }

    private fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun toggleTorch(): Boolean {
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
        return torchOn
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

    private fun toggleRotate(): Boolean? {
        if (!ensureWrite()) return null
        val cur = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
        Settings.System.putInt(
            contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            if (cur == 1) 0 else 1
        )
        return cur != 1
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
