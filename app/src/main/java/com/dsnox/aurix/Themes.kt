package com.dsnox.aurix

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class AppTheme(
    val id: String, val name: String, val category: String, val price: Int,
    val bg: Int, val bg2: Int, val card: Int, val accent: Int, val animated: Boolean = false,
    val style: String = "plain",
)

object Themes {
    private fun t(id: String, name: String, style: String, price: Int, bg: String, bg2: String,
                  card: String, accent: String, animated: Boolean = false) =
        AppTheme(id, name, if (animated) "Animated" else if (price == 0) "Free" else "Wallpaper", price,
            Color.parseColor(bg), Color.parseColor(bg2), Color.parseColor(card), Color.parseColor(accent), animated, style)

    val all = listOf(
        t("nova", "Nova", "plain", 0, "#0F0F10", "#0F0F10", "#1C1C1F", "#2ECC71"),
        t("ocean", "Ocean Waves", "waves", 0, "#031B34", "#0A6FB8", "#0B2A4A", "#46C8FF", true),
        t("aurora", "Aurora", "aurora", Config.ANIMATED_PRICE, "#04121A", "#0B3B3A", "#0F2A2C", "#2EF2B0", true),
        t("synth", "Synthwave", "synth", Config.ANIMATED_PRICE, "#1B0536", "#FF3D81", "#2B0B4D", "#FF4DA6", true),
        t("starry", "Starry Night", "starry", Config.BASIC_PRICE, "#040A22", "#14307A", "#0E1A3F", "#7FB2FF"),
        t("desert", "Desert Dunes", "dunes", Config.BASIC_PRICE, "#2A1205", "#E8702A", "#3E1E0E", "#FFB066"),
        t("crystal", "Crystal", "lowpoly", Config.BASIC_PRICE, "#140A2E", "#5B2DB8", "#24144B", "#B58CFF"),
        t("hex", "Hex Tech", "hex", Config.BASIC_PRICE, "#02090D", "#06303A", "#0B1D24", "#19E3E3"),
        t("sakura", "Sakura", "petals", Config.BASIC_PRICE, "#2A0F1E", "#B03A6B", "#43182E", "#FF9BC4"),
        t("gold", "Gold Luxe", "diamonds", Config.BASIC_PRICE, "#0C0A04", "#3A2C08", "#1D1708", "#F5C542"),
        t("carbon", "Carbon Red", "stripes", Config.BASIC_PRICE, "#0A0A0A", "#3A0A0F", "#1A1012", "#FF3B4E"),
        t("city", "Neon City", "city", Config.BASIC_PRICE, "#0A0724", "#3B0F5E", "#17103A", "#FF4FD8"),
        t("forest", "Misty Forest", "mountains", Config.BASIC_PRICE, "#04120A", "#1C5A33", "#0C2316", "#5BE38A"),
        t("nebula", "Galaxy", "nebula", Config.BASIC_PRICE, "#0A0418", "#3A1272", "#1B0E3A", "#C07BFF"),
        t("sunset", "Sunset", "sunset", Config.BASIC_PRICE, "#2B0A1A", "#FF7A3D", "#451428", "#FFC15E"),
    )

    var current = all[0]
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("theme", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val id = prefs(context).getString("id", all[0].id)
        current = all.firstOrNull { it.id == id && (it.price == 0 || Wallet(context).owns(it.id)) } ?: all[0]
    }

    fun apply(context: Context, theme: AppTheme) {
        prefs(context).edit().putString("id", theme.id).apply()
        current = theme
    }

    /** The wallpaper of a theme, dimmed a little so that lists on top of it stay easy to read. */
    fun background(theme: AppTheme): Drawable =
        if (theme.style == "plain") ColorDrawable(theme.bg)
        else android.graphics.drawable.LayerDrawable(arrayOf(WallpaperArt(theme, theme.animated),
            ColorDrawable(Color.argb(105, 0, 0, 0))))
}

/** A gradient that slowly drifts; it stops drawing frames when its view goes away. */
class MovingGradient(private val a: Int, private val b: Int, private val moves: Boolean = true) :
    Drawable(), Animatable {
    private val paint = Paint()
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7000
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            if (callback == null) cancel() else invalidateSelf()
        }
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        paint.shader = LinearGradient(w * phase, 0f, w * (1 - phase), h, a, b, Shader.TileMode.MIRROR)
        canvas.drawRect(bounds, paint)
        if (moves && ValueAnimator.areAnimatorsEnabled() && !animator.isStarted && isVisible) animator.start()
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (!visible) animator.cancel()
        return super.setVisible(visible, restart)
    }

    override fun start() = animator.start()
    override fun stop() = animator.cancel()
    override fun isRunning() = animator.isRunning
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }
    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/**
 * Wallpaper of a theme, drawn in code. Every style is its own picture (aurora, dunes, city...), so themes
 * are different designs and not one design in different colours. Some styles move slowly.
 */
class WallpaperArt(private val theme: AppTheme, private val animate: Boolean = false) : Drawable(), Animatable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 14000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            if (callback == null) cancel() else invalidateSelf()
        }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * k).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
    }

    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    private fun fillSky(c: Canvas, w: Float, h: Float, top: Int, bottom: Int, to: Float = h) {
        paint.shader = LinearGradient(0f, 0f, 0f, to, top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    private fun stars(c: Canvas, w: Float, h: Float, r: java.util.Random, count: Int, maxY: Float) {
        val u = w / 360f
        repeat(count) {
            paint.color = Color.argb(70 + r.nextInt(185), 255, 255, 255)
            c.drawCircle(w * r.nextFloat(), maxY * r.nextFloat(), (0.5f + r.nextFloat() * 1.5f) * u, paint)
        }
    }

    private fun glow(c: Canvas, x: Float, y: Float, radius: Float, color: Int, a: Int) {
        paint.shader = RadialGradient(x, y, radius, alpha(color, a), alpha(color, 0), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, radius, paint)
        paint.shader = null
    }

    private fun hills(c: Canvas, w: Float, h: Float, base: Float, amp: Float, freq: Float, offset: Float, color: Int) {
        path.reset()
        path.moveTo(0f, h)
        val steps = 48
        for (i in 0..steps) {
            val x = w * i / steps
            path.lineTo(x, base + sin(i.toFloat() / steps * 2f * Math.PI.toFloat() * freq + offset) * amp)
        }
        path.lineTo(w, h)
        path.close()
        paint.color = color
        c.drawPath(path, paint)
    }

    private fun peaks(c: Canvas, w: Float, h: Float, r: java.util.Random, base: Float, height: Float, color: Int) {
        path.reset()
        path.moveTo(0f, h)
        path.lineTo(0f, base)
        var x = 0f
        while (x < w) {
            x += w * (0.10f + r.nextFloat() * 0.14f)
            path.lineTo(x.coerceAtMost(w), base - height * (0.35f + r.nextFloat() * 0.65f))
            x += w * (0.06f + r.nextFloat() * 0.10f)
            path.lineTo(x.coerceAtMost(w), base - height * r.nextFloat() * 0.25f)
        }
        path.lineTo(w, h)
        path.close()
        paint.color = color
        c.drawPath(path, paint)
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val u = w / 360f
        val r = java.util.Random(theme.id.hashCode().toLong())
        val tau = 2f * Math.PI.toFloat()
        val bg = theme.bg
        val bg2 = theme.bg2
        val acc = theme.accent
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.clipRect(0f, 0f, w, h)
        paint.reset()
        paint.isAntiAlias = true
        when (theme.style) {
            "aurora" -> {
                fillSky(canvas, w, h, bg, mix(bg, bg2, 0.6f))
                stars(canvas, w, h, r, 90, h * 0.6f)
                for (i in 0 until 4) {
                    val base = h * (0.16f + 0.13f * i)
                    val amp = h * 0.045f * (1f + i * 0.25f)
                    val thick = h * 0.20f
                    val color = if (i % 2 == 0) acc else mix(acc, Color.parseColor("#7A5CFF"), 0.6f)
                    val steps = 40
                    path.reset()
                    for (s in 0..steps) {
                        val x = w * s / steps
                        val y = base + sin(s.toFloat() / steps * tau * (1.1f + 0.3f * i) + i * 1.7f + phase * tau) * amp
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    for (s in steps downTo 0) {
                        val x = w * s / steps
                        val y = base + sin(s.toFloat() / steps * tau * (1.1f + 0.3f * i) + i * 1.7f + phase * tau) * amp +
                            thick * (0.75f + 0.25f * sin(s * 0.45f + i + phase * tau))
                        path.lineTo(x, y)
                    }
                    path.close()
                    paint.shader = LinearGradient(0f, base - amp, 0f, base + thick, alpha(color, 170), alpha(color, 0), Shader.TileMode.CLAMP)
                    canvas.drawPath(path, paint)
                    paint.shader = null
                }
                peaks(canvas, w, h, r, h * 0.95f, h * 0.16f, Color.parseColor("#05100F"))
            }
            "starry" -> {
                fillSky(canvas, w, h, bg, bg2)
                stars(canvas, w, h, r, 220, h * 0.85f)
                repeat(7) {
                    val x = w * r.nextFloat(); val y = h * 0.7f * r.nextFloat(); val s = (4f + r.nextFloat() * 5f) * u
                    paint.color = Color.argb(200, 255, 255, 255)
                    paint.strokeWidth = 1f * u
                    canvas.drawLine(x - s, y, x + s, y, paint)
                    canvas.drawLine(x, y - s, x, y + s, paint)
                }
                val mr = w * 0.13f; val mx = w * 0.70f; val my = h * 0.20f
                glow(canvas, mx, my, mr * 3.6f, Color.rgb(200, 220, 255), 80)
                val moon = Path().apply { addCircle(mx, my, mr, Path.Direction.CW) }
                val cut = Path().apply { addCircle(mx + mr * 0.5f, my - mr * 0.2f, mr * 0.92f, Path.Direction.CW) }
                moon.op(cut, Path.Op.DIFFERENCE)
                paint.color = Color.rgb(255, 244, 214)
                canvas.drawPath(moon, paint)
                peaks(canvas, w, h, r, h * 0.97f, h * 0.2f, Color.parseColor("#050A1C"))
            }
            "synth" -> {
                val hor = h * 0.60f
                fillSky(canvas, w, h, bg, bg2, hor)
                stars(canvas, w, h, r, 60, hor * 0.7f)
                val sr = w * 0.30f; val sx = w / 2f; val sy = hor - sr * 0.45f
                glow(canvas, sx, sy, sr * 2f, acc, 110)
                paint.shader = LinearGradient(0f, sy - sr, 0f, sy + sr, Color.rgb(255, 232, 102), acc, Shader.TileMode.CLAMP)
                canvas.drawCircle(sx, sy, sr, paint)
                paint.shader = null
                for (k in 0 until 7) {
                    val y = sy + sr * 0.08f + k * sr * 0.15f
                    if (y > hor) break
                    paint.color = mix(bg, bg2, y / hor)
                    canvas.drawRect(sx - sr, y, sx + sr, y + (2f + k * 0.045f * sr / 2f), paint)
                }
                paint.shader = LinearGradient(0f, hor, 0f, h, mix(bg, Color.BLACK, 0.5f), Color.BLACK, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, hor, w, h, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.4f * u
                paint.color = alpha(acc, 170)
                for (i in -12..12) canvas.drawLine(w / 2f + i * w * 0.025f, hor, w / 2f + i * w * 0.30f, h, paint)
                for (k in 0 until 10) {
                    val t = ((k + phase * 10f) % 10f) / 10f
                    val y = hor + (h - hor) * t * t
                    paint.color = alpha(acc, (60 + 140 * t).toInt())
                    canvas.drawLine(0f, y, w, y, paint)
                }
                paint.style = Paint.Style.FILL
                paint.shader = LinearGradient(0f, hor - h * 0.05f, 0f, hor, alpha(acc, 0), alpha(acc, 120), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, hor - h * 0.05f, w, hor, paint)
                paint.shader = null
            }
            "dunes" -> {
                fillSky(canvas, w, h, bg, bg2, h * 0.7f)
                glow(canvas, w * 0.68f, h * 0.30f, w * 0.55f, Color.rgb(255, 210, 140), 120)
                paint.color = Color.rgb(255, 236, 190)
                canvas.drawCircle(w * 0.68f, h * 0.30f, w * 0.12f, paint)
                for (i in 0 until 5) {
                    hills(canvas, w, h, h * (0.50f + 0.095f * i), h * 0.035f, 0.8f + 0.25f * i, i * 2.1f,
                        mix(mix(bg2, acc, 0.15f), mix(bg, Color.BLACK, 0.3f), i / 4f))
                }
            }
            "waves" -> {
                fillSky(canvas, w, h, bg, bg2)
                glow(canvas, w * 0.5f, h * 0.18f, w * 0.7f, acc, 70)
                for (i in 0 until 7) {
                    val dir = if (i % 2 == 0) 1f else -1f
                    hills(canvas, w, h, h * (0.30f + 0.095f * i), h * 0.02f * (1f + i * 0.15f), 1.3f + 0.35f * i,
                        i * 1.3f + dir * phase * tau,
                        alpha(mix(Color.WHITE, acc, 0.35f + i * 0.08f), 22 + i * 14))
                }
            }
            "lowpoly" -> {
                fillSky(canvas, w, h, bg, bg2)
                val cols = 6; val rows = 12
                val px = Array(rows + 1) { row -> FloatArray(cols + 1) { col ->
                    (col * w / cols) + if (col in 1 until cols) (r.nextFloat() - 0.5f) * w / cols * 0.7f else 0f } }
                val py = Array(rows + 1) { row -> FloatArray(cols + 1) { _ ->
                    (row * h / rows) + if (row in 1 until rows) (r.nextFloat() - 0.5f) * h / rows * 0.7f else 0f } }
                for (row in 0 until rows) for (col in 0 until cols) {
                    for (half in 0..1) {
                        path.reset()
                        if (half == 0) {
                            path.moveTo(px[row][col], py[row][col]); path.lineTo(px[row][col + 1], py[row][col + 1])
                            path.lineTo(px[row + 1][col], py[row + 1][col])
                        } else {
                            path.moveTo(px[row][col + 1], py[row][col + 1]); path.lineTo(px[row + 1][col + 1], py[row + 1][col + 1])
                            path.lineTo(px[row + 1][col], py[row + 1][col])
                        }
                        path.close()
                        val shade = (row.toFloat() / rows) * 0.8f + (r.nextFloat() - 0.5f) * 0.28f
                        paint.color = mix(mix(bg, bg2, shade), acc, 0.12f * r.nextFloat())
                        canvas.drawPath(path, paint)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 0.8f * u
                        paint.color = alpha(Color.WHITE, 22)
                        canvas.drawPath(path, paint)
                        paint.style = Paint.Style.FILL
                    }
                }
            }
            "hex" -> {
                fillSky(canvas, w, h, bg, bg2)
                glow(canvas, w * 0.5f, h * 0.25f, w * 0.9f, acc, 60)
                val rad = w / 6.5f
                paint.strokeWidth = 1.2f * u
                var col = 0
                var x = 0f
                while (x < w + rad) {
                    var y = if (col % 2 == 0) 0f else rad * 0.866f
                    while (y < h + rad) {
                        path.reset()
                        for (k in 0..5) {
                            val a = k * Math.PI.toFloat() / 3f
                            val px = x + rad * 0.94f * kotlin.math.cos(a); val py = y + rad * 0.94f * sin(a)
                            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        path.close()
                        if (r.nextFloat() < 0.14f) {
                            paint.style = Paint.Style.FILL
                            paint.color = alpha(acc, 25 + r.nextInt(55))
                            canvas.drawPath(path, paint)
                        }
                        paint.style = Paint.Style.STROKE
                        paint.color = alpha(acc, 60)
                        canvas.drawPath(path, paint)
                        y += rad * 1.732f
                    }
                    x += rad * 1.5f
                    col++
                }
                paint.style = Paint.Style.FILL
            }
            "petals" -> {
                fillSky(canvas, w, h, bg, bg2)
                glow(canvas, w * 0.8f, h * 0.15f, w * 0.7f, Color.rgb(255, 200, 220), 70)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 5f * u
                paint.color = alpha(Color.rgb(60, 24, 30), 230)
                path.reset()
                path.moveTo(w, h * 0.08f)
                path.cubicTo(w * 0.7f, h * 0.12f, w * 0.45f, h * 0.2f, w * 0.1f, h * 0.30f)
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.FILL
                repeat(70) {
                    val x = w * r.nextFloat(); val y = h * r.nextFloat(); val s = (5f + r.nextFloat() * 11f) * u
                    canvas.save()
                    canvas.translate(x, y)
                    canvas.rotate(r.nextFloat() * 360f)
                    paint.color = alpha(mix(Color.WHITE, acc, r.nextFloat()), 130 + r.nextInt(110))
                    canvas.drawOval(-s, -s * 0.55f, s, s * 0.55f, paint)
                    canvas.restore()
                }
            }
            "diamonds" -> {
                fillSky(canvas, w, h, bg, bg2)
                glow(canvas, w * 0.5f, h * 0.35f, w * 0.9f, acc, 55)
                val step = w / 5f
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f * u
                paint.color = alpha(acc, 70)
                var k = -h
                while (k < w + h) {
                    canvas.drawLine(k, 0f, k + h, h, paint)
                    canvas.drawLine(k + h, 0f, k, h, paint)
                    k += step
                }
                paint.style = Paint.Style.FILL
                repeat(14) {
                    val cx = (r.nextInt(6) * step); val cy = (r.nextInt((h / step).toInt() + 1) * step)
                    path.reset()
                    path.moveTo(cx, cy - step / 2f); path.lineTo(cx + step / 2f, cy)
                    path.lineTo(cx, cy + step / 2f); path.lineTo(cx - step / 2f, cy); path.close()
                    paint.color = alpha(acc, 14 + r.nextInt(30))
                    canvas.drawPath(path, paint)
                }
            }
            "stripes" -> {
                fillSky(canvas, w, h, bg, bg2)
                val band = w * 0.11f
                var k = -h
                var i = 0
                while (k < w) {
                    path.reset()
                    path.moveTo(k, h); path.lineTo(k + band, h); path.lineTo(k + band + h * 0.7f, 0f); path.lineTo(k + h * 0.7f, 0f)
                    path.close()
                    paint.color = alpha(Color.WHITE, if (i % 2 == 0) 9 else 3)
                    canvas.drawPath(path, paint)
                    k += band * 1.6f
                    i++
                }
                paint.style = Paint.Style.STROKE
                for (j in 0 until 2) {
                    paint.strokeWidth = (4f - j) * u
                    paint.color = alpha(acc, 230 - j * 100)
                    canvas.drawLine(w * (0.25f + 0.08f * j), h, w * (0.95f + 0.08f * j), h * 0.12f, paint)
                }
                paint.style = Paint.Style.FILL
                glow(canvas, w * 0.9f, h * 0.15f, w * 0.7f, acc, 70)
            }
            "city" -> {
                fillSky(canvas, w, h, bg, bg2, h * 0.9f)
                stars(canvas, w, h, r, 80, h * 0.4f)
                glow(canvas, w * 0.5f, h * 0.78f, w * 0.9f, acc, 90)
                for (layer in 0 until 3) {
                    var x = -w * 0.02f
                    while (x < w) {
                        val bw = w * (0.07f + r.nextFloat() * 0.09f)
                        val bh = h * (0.14f + r.nextFloat() * 0.26f) * (1.25f - layer * 0.25f)
                        val top = h - bh - h * 0.03f * (2 - layer) * 0f
                        paint.color = mix(mix(bg, bg2, 0.5f), Color.BLACK, 0.35f + layer * 0.25f)
                        canvas.drawRect(x, top, x + bw, h, paint)
                        val win = 3.2f * u
                        var wy = top + 8f * u
                        while (wy < h - 8f * u) {
                            var wx = x + 5f * u
                            while (wx < x + bw - 6f * u) {
                                if (r.nextFloat() < 0.35f) {
                                    paint.color = alpha(if (r.nextBoolean()) acc else Color.rgb(255, 224, 140), 120 + 40 * layer)
                                    canvas.drawRect(wx, wy, wx + win, wy + win * 1.4f, paint)
                                }
                                wx += win * 2.4f
                            }
                            wy += win * 3.2f
                        }
                        x += bw + w * 0.004f
                    }
                }
            }
            "mountains" -> {
                fillSky(canvas, w, h, bg, bg2, h * 0.8f)
                glow(canvas, w * 0.25f, h * 0.2f, w * 0.5f, Color.rgb(220, 255, 230), 80)
                paint.color = Color.argb(200, 235, 255, 240)
                canvas.drawCircle(w * 0.25f, h * 0.2f, w * 0.07f, paint)
                for (i in 0 until 3) {
                    peaks(canvas, w, h, r, h * (0.55f + 0.14f * i), h * 0.22f, mix(mix(bg2, Color.WHITE, 0.10f), bg, i / 2.2f))
                    paint.shader = LinearGradient(0f, h * (0.50f + 0.14f * i), 0f, h * (0.62f + 0.14f * i),
                        alpha(Color.WHITE, 0), alpha(Color.WHITE, 38), Shader.TileMode.CLAMP)
                    canvas.drawRect(0f, h * (0.50f + 0.14f * i), w, h * (0.62f + 0.14f * i), paint)
                    paint.shader = null
                }
                var x = 0f
                paint.color = mix(bg, Color.BLACK, 0.55f)
                while (x < w) {
                    val th = h * (0.06f + r.nextFloat() * 0.07f)
                    for (k in 0 until 3) {
                        path.reset()
                        path.moveTo(x, h - th * (0.55f + 0.2f * k)); path.lineTo(x + th * 0.25f * (3 - k) * 0.6f + th * 0.12f, h - th * (0.1f * k))
                        path.lineTo(x - th * 0.25f * (3 - k) * 0.6f - th * 0.12f, h - th * (0.1f * k)); path.close()
                    }
                    path.reset()
                    path.moveTo(x, h - th); path.lineTo(x + th * 0.32f, h); path.lineTo(x - th * 0.32f, h); path.close()
                    canvas.drawPath(path, paint)
                    x += w * (0.035f + r.nextFloat() * 0.05f)
                }
            }
            "nebula" -> {
                fillSky(canvas, w, h, bg, bg2)
                val tints = intArrayOf(acc, Color.rgb(90, 120, 255), Color.rgb(255, 90, 170), mix(acc, Color.WHITE, 0.3f), Color.rgb(60, 200, 255))
                for (i in 0 until 6) {
                    val cx = w * r.nextFloat(); val cy = h * (0.1f + 0.8f * r.nextFloat())
                    glow(canvas, cx + sin(phase * tau + i) * 10f * u, cy, w * (0.4f + 0.5f * r.nextFloat()), tints[i % tints.size], 95)
                }
                stars(canvas, w, h, r, 200, h)
                val sx = w * 0.2f; val sy = h * 0.16f
                glow(canvas, sx, sy, 28f * u, Color.WHITE, 200)
                paint.color = Color.WHITE
                paint.strokeWidth = 1.2f * u
                canvas.drawLine(sx - 26f * u, sy, sx + 26f * u, sy, paint)
                canvas.drawLine(sx, sy - 26f * u, sx, sy + 26f * u, paint)
            }
            "sunset" -> {
                val hor = h * 0.62f
                paint.shader = LinearGradient(0f, 0f, 0f, hor, intArrayOf(bg, bg2, mix(acc, Color.WHITE, 0.15f)),
                    floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, hor, paint)
                paint.shader = null
                val sr = w * 0.24f
                glow(canvas, w / 2f, hor, sr * 3f, acc, 140)
                paint.color = mix(acc, Color.WHITE, 0.55f)
                canvas.drawCircle(w / 2f, hor - sr * 0.15f, sr, paint)
                for (i in 0 until 4) {
                    paint.color = alpha(bg, 150)
                    val y = hor - sr * 0.9f + i * sr * 0.32f
                    canvas.drawRoundRect(w * (0.05f + 0.1f * i), y, w * (0.55f + 0.1f * i), y + 5f * u, 3f * u, 3f * u, paint)
                }
                paint.shader = LinearGradient(0f, hor, 0f, h, mix(bg2, Color.BLACK, 0.5f), Color.BLACK, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, hor, w, h, paint)
                paint.shader = null
                for (k in 0 until 14) {
                    val y = hor + (h - hor) * (k / 14f) * (k / 14f) + 4f * u
                    val half = sr * (1f - k / 16f)
                    paint.color = alpha(acc, 150 - k * 9)
                    canvas.drawRect(w / 2f - half, y, w / 2f + half, y + 2.2f * u, paint)
                }
                peaks(canvas, w, h, r, hor + h * 0.01f, h * 0.12f, Color.parseColor("#12040A"))
            }
            else -> {
                fillSky(canvas, w, h, bg, mix(bg, acc, 0.10f))
                glow(canvas, w * 0.5f, h * 1.02f, w * 0.9f, acc, 70)
            }
        }
        canvas.restore()
        if (animate && ValueAnimator.areAnimatorsEnabled() && !animator.isStarted && isVisible) animator.start()
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (!visible) animator.cancel()
        return super.setVisible(visible, restart)
    }

    override fun start() = animator.start()
    override fun stop() = animator.cancel()
    override fun isRunning() = animator.isRunning
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }
    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
