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
