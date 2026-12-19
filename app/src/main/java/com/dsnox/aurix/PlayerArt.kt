package com.dsnox.aurix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A turning record with a ring of bars around it that follows the music that is playing. */
class VinylView(context: Context) : View(context) {
    var playing = false
    private var art: Bitmap? = null
    private var angle = 0f
    private var last = SystemClock.uptimeMillis()
    private val smooth = FloatArray(Spectrum.BANDS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun setArt(bitmap: Bitmap?) {
        art = bitmap
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = min(64L, now - last)
        last = now
        if (playing) angle = (angle + dt * 0.06f) % 360f

        // Bars rise fast and fall slowly. When nothing is measured they sink to zero.
        val fresh = playing && System.nanoTime() / 1_000_000 - Spectrum.updated < 250
        for (i in smooth.indices) {
            val target = if (fresh) Spectrum.levels[i] else 0f
            smooth[i] = if (target > smooth[i]) target else max(target, smooth[i] - dt * 0.0016f)
        }

        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.64f
        drawBars(canvas, cx, cy, r)

        canvas.save()
        canvas.rotate(angle, cx, cy)
        paint.shader = RadialGradient(cx, cy, r, intArrayOf(Color.parseColor("#2B2B2E"), Color.parseColor("#0E0E10")),
            floatArrayOf(0.35f, 1f), Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.parseColor("#22FFFFFF")
        var g = r * 0.5f
        while (g < r - 4f) {
            canvas.drawCircle(cx, cy, g, paint)
            g += r * 0.07f
        }
        // A small shine, so that the turning can be seen.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.06f
        paint.color = Color.parseColor("#14FFFFFF")
        canvas.drawArc(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f, -50f, 40f, false, paint)
        canvas.drawArc(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f, 130f, 40f, false, paint)

        val label = r * 0.46f
        paint.style = Paint.Style.FILL
        val picture = art
        if (picture != null) {
            paint.shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                val m = android.graphics.Matrix()
                val k = 2 * label / min(picture.width, picture.height)
                m.postScale(k, k)
                m.postTranslate(cx - picture.width * k / 2, cy - picture.height * k / 2)
                setLocalMatrix(m)
            }
        } else {
            paint.shader = LinearGradient(cx, cy - label, cx, cy + label,
                intArrayOf(Color.parseColor("#6D4AA8"), Color.parseColor("#2A8F9E"), Color.parseColor("#B8A24A")),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, label, paint)
        paint.shader = null
        paint.color = Color.BLACK
        canvas.drawCircle(cx, cy, r * 0.045f, paint)
        canvas.restore()
        if (playing || smooth.any { it > 0.01f }) postInvalidateOnAnimation()
    }

    private fun drawBars(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val count = Spectrum.BANDS * 2
        val inner = r * 1.07f
        val longest = r * 0.34f
        bar.strokeWidth = max(2f, r * 0.028f)
        for (i in 0 until count) {
            // The two halves mirror each other; the lowest pitch is at the top.
            val band = if (i < Spectrum.BANDS) i else count - 1 - i
            val level = smooth[band]
            val a = (-PI / 2 + 2 * PI * i / count).toFloat()
            val len = r * 0.05f + longest * level
            bar.color = Color.argb((90 + 165 * level).toInt(), 39, 211, 122)
            canvas.drawLine(cx + cos(a) * inner, cy + sin(a) * inner, cx + cos(a) * (inner + len), cy + sin(a) * (inner + len), bar)
        }
    }
}

/** Animated wallpapers for the music screen. [theme] picks one of [NAMES]. */
class PlayerBackground(context: Context, theme: Int = 0) : View(context) {
    var theme = theme
        set(value) {
            field = value.coerceIn(0, NAMES.size - 1)
            invalidate()
        }
    private val begin = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rnd = java.util.Random(7)
    private val seeds = Array(80) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val t = (SystemClock.uptimeMillis() - begin) / 1000f
        paint.shader = null
        paint.style = Paint.Style.FILL
        when (theme) {
            0 -> {
                c.drawColor(Color.parseColor("#07080A"))
                glow(c, w / 2, h * 0.62f, h * 0.55f, "#44361A", 0.9f)
                seeds.take(60).forEach { s ->
                    paint.color = Color.argb((40 + 200 * (0.5f + 0.5f * sin(t * (0.6f + s[2]) + s[3] * 9f))).toInt().coerceIn(0, 255), 255, 255, 255)
                    c.drawCircle(s[0] * w, s[1] * h * 0.7f, 1f + s[2] * 1.8f, paint)
                }
            }
            1 -> {
                c.drawColor(Color.parseColor("#0A0214"))
                glow(c, w * (0.25f + 0.1f * sin(t * 0.7f)), h * 0.25f, h * 0.55f, "#FF2E93", 0.55f)
                glow(c, w * (0.75f + 0.1f * cos(t * 0.5f)), h * 0.78f, h * 0.6f, "#1FD1FF", 0.5f)
            }
            2 -> {
                paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#26103A"), Color.parseColor("#FF7A45"), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                for (k in 0 until 4) {
                    path.reset()
                    path.moveTo(0f, h)
                    var x = 0f
                    while (x <= w + 12f) {
                        path.lineTo(x, h * (0.62f + k * 0.09f) + 18f * sin(x / w * 6f + t * (0.8f + k * 0.3f) + k))
                        x += 12f
                    }
                    path.lineTo(w, h)
                    path.close()
                    paint.color = Color.argb(46, 255, 255, 255)
                    c.drawPath(path, paint)
                }
            }
            3 -> {
                c.drawColor(Color.parseColor("#03100F"))
                val colors = listOf("#22E59A", "#7A5CFF", "#18B8D8")
                for (k in 0 until 3) {
                    glow(c, w * (0.2f + 0.3f * k + 0.1f * sin(t * 0.4f + k)), h * (0.3f + 0.15f * cos(t * 0.3f + k * 2)), h * 0.45f, colors[k], 0.4f)
                }
            }
            4 -> {
                c.drawColor(Color.BLACK)
                paint.style = Paint.Style.STROKE
                seeds.forEach { s ->
                    val p = (t * (0.25f + s[2] * 0.4f) + s[3]) % 1f
                    val a = s[0] * 2f * PI.toFloat()
                    val d0 = p * p * max(w, h) * 0.8f
                    val d1 = d0 + 8f + p * 120f
                    paint.strokeWidth = 1f + p * 3f
                    paint.color = Color.HSVToColor((255 * p).toInt().coerceIn(0, 255), floatArrayOf(s[1] * 360f, 0.5f, 1f))
                    c.drawLine(w / 2 + cos(a) * d0, h / 2 + sin(a) * d0, w / 2 + cos(a) * d1, h / 2 + sin(a) * d1, paint)
                }
            }
            else -> {
                paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#3B0A1E"), Color.parseColor("#12040A"), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
                seeds.take(45).forEach { s ->
                    val p = (t * (0.05f + s[2] * 0.07f) + s[1]) % 1f
                    val x = s[0] * w + 24f * sin(t * (0.7f + s[3]) + s[1] * 9f)
                    c.save()
                    c.rotate(t * 30f * (s[2] - 0.5f) + s[3] * 360f, x, p * (h + 40f) - 20f)
                    paint.color = Color.argb(170, 255, (60 + 80 * s[3]).toInt(), (110 + 70 * s[2]).toInt())
                    c.drawOval(x - 6f - 5f * s[2], p * (h + 40f) - 20f - 3f, x + 6f + 5f * s[2], p * (h + 40f) - 20f + 3f, paint)
                    c.restore()
                }
            }
        }
        // A dark veil keeps the text easy to read.
        paint.color = Color.argb(70, 0, 0, 0)
        c.drawRect(0f, 0f, w, h, paint)
        postInvalidateOnAnimation()
    }

    private fun glow(c: Canvas, x: Float, y: Float, radius: Float, color: String, alpha: Float) {
        val base = Color.parseColor(color)
        paint.shader = RadialGradient(x, y, radius, Color.argb((255 * alpha).toInt(), Color.red(base), Color.green(base), Color.blue(base)),
            Color.argb(0, Color.red(base), Color.green(base), Color.blue(base)), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
    }

    companion object {
        val NAMES = listOf("Starry Night", "Neon Pulse", "Sunset Waves", "Aurora", "Warp Speed", "Rose Petals")
    }
}

/** An up-and-down slider for one equalizer band. */
class VerticalSlider(context: Context, private val min: Int, private val max: Int, value: Int,
                     private val changed: (Int) -> Unit) : View(context) {
    private var value = value
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun setLevel(level: Int) {
        value = level.coerceIn(min, max)
        invalidate()
    }

    private fun pad() = context.dp(14).toFloat()

    private fun knobY() = pad() + (max - value).toFloat() / (max - min).coerceAtLeast(1) * (height - 2 * pad())

    override fun onDraw(c: Canvas) {
        val x = width / 2f
        val y = knobY()
        paint.strokeWidth = context.dp(3).toFloat()
        paint.color = Color.parseColor("#B8B8BC")
        c.drawLine(x, pad(), x, y, paint)
        paint.color = ACCENT
        c.drawLine(x, y, x, height - pad(), paint)
        paint.color = Color.WHITE
        c.drawCircle(x, y, context.dp(10).toFloat(), paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val k = ((e.y - pad()) / (height - 2 * pad())).coerceIn(0f, 1f)
                value = max - (k * (max - min)).toInt()
                changed(value)
                invalidate()
            }
        }
        return true
    }
}
