package com.vk.glassos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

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
            "alarm" -> {
                c.drawCircle(50f, 56f, 22f, stroke)
                c.drawLine(50f, 56f, 50f, 42f, stroke)
                c.drawLine(50f, 56f, 60f, 62f, stroke)
                c.drawLine(24f, 30f, 34f, 22f, stroke)
                c.drawLine(76f, 30f, 66f, 22f, stroke)
            }
            "battery" -> {
                stroke.strokeWidth = 5f
                c.drawRoundRect(RectF(20f, 36f, 74f, 66f), 7f, 7f, stroke)
                c.drawRoundRect(RectF(77f, 46f, 82f, 56f), 2f, 2f, fillP)
                c.drawRoundRect(RectF(27f, 43f, 52f, 59f), 3f, 3f, fillP)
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
            "minus" -> {
                stroke.strokeWidth = 10f
                c.drawLine(28f, 50f, 72f, 50f, stroke)
            }
            "plus" -> {
                stroke.strokeWidth = 10f
                c.drawLine(28f, 50f, 72f, 50f, stroke)
                c.drawLine(50f, 28f, 50f, 72f, stroke)
            }
            "resize" -> {
                stroke.strokeWidth = 6f
                c.drawLine(38f, 62f, 62f, 38f, stroke)
                tri(c, 70f, 30f, 52f, 32f, 68f, 48f)
                tri(c, 30f, 70f, 48f, 68f, 32f, 52f)
            }
            else -> {}
        }
        c.restore()
    }
}

class GlyphView(ctx: Context, private val kind: String, color0: Int) : View(ctx) {
    var color: Int = color0
        set(v) {
            field = v
            invalidate()
        }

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
