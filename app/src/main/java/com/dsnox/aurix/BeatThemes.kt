package com.dsnox.aurix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Six moving 3D scenes for the music player. Every scene has 250 or more pieces that are placed in
 * depth with a simple perspective, and all of them jump with the bass of the song that is playing.
 */
class PlayerBackground(context: Context, theme: Int = 0) : View(context) {
    var theme = theme
        set(value) {
            field = value.coerceIn(0, NAMES.size - 1)
            invalidate()
        }

    /** Without sound (previews, a paused song) a steady drum beat is imitated when [demo] is true. */
    var demo = true

    private val begin = SystemClock.uptimeMillis()
    private var last = begin
    private var pulse = 0f
    private var bass = 0f
    private var average = 0.1f
    private var lastBeat = 0L
    private var spin = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rnd = java.util.Random(11)

    /** Random numbers per piece: x, y, z, speed, size, hue. */
    private val count = 260
    private val seeds = Array(count) { FloatArray(6) { rnd.nextFloat() } }

    /** Current beat strength from 0 to 1. */
    val beat get() = pulse

    private fun listen(now: Long, dt: Float) {
        val fresh = now - Spectrum.updated < 400
        if (fresh) {
            var sum = 0f
            for (i in 0 until 5) sum += Spectrum.levels[i]
            bass = sum / 5f
            average = average * 0.95f + bass * 0.05f
            if (bass > average * 1.25f + 0.04f && now - lastBeat > 170) {
                lastBeat = now
                pulse = 1f
            }
        } else if (demo) {
            // About 112 beats a minute, with a softer off-beat.
            val phase = ((now - begin) % 535L) / 535f
            pulse = max(pulse, if (phase < dt * 2f) 1f else 0f)
            bass = pulse
        } else {
            bass *= 0.9f
        }
        pulse *= 0.5f.pow(dt / 0.13f)
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - last) / 1000f).coerceIn(0.001f, 0.1f)
        last = now
        listen(now, dt)
        val t = (now - begin) / 1000f
        spin += dt * (0.25f + pulse * 1.6f)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        c.save()
        c.clipRect(0f, 0f, w, h)
        paint.shader = null
        paint.style = Paint.Style.FILL
        when (theme) {
            0 -> tunnel(c, w, h, t, dt)
            1 -> galaxy(c, w, h, t)
            2 -> grid(c, w, h, t)
            3 -> crystals(c, w, h, t)
            4 -> bubbles(c, w, h, t)
            5 -> embers(c, w, h, t)
            6 -> petals(c, w, h, t)
            7 -> noteDots(c, w, h, t)
            8 -> smoke(c, w, h, t)
            9 -> streaks(c, w, h, t)
            else -> garden(c, w, h, t)
        }
        // A dark veil keeps the text easy to read.
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(60, 0, 0, 0)
        c.drawRect(0f, 0f, w, h, paint)
        c.restore()
        postInvalidateOnAnimation()
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        val alpha = (255 * a).toInt().coerceIn(0, 255)
        paint.shader = RadialGradient(x, y, max(1f, r), Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)), Shader.TileMode.CLAMP)
        c.drawRect(x - r, y - r, x + r, y + r, paint)
        paint.shader = null
    }

    private fun hue(h: Float, s: Float, v: Float, a: Int = 255) =
        Color.HSVToColor(a.coerceIn(0, 255), floatArrayOf(((h % 1f) + 1f) % 1f * 360f, s, v))

    // 0: stars rush toward you along a tunnel and the tunnel rings jump on every beat.
    private fun tunnel(c: Canvas, w: Float, h: Float, t: Float, dt: Float) {
        c.drawColor(Color.parseColor("#05010F"))
        val cx = w / 2f
        val cy = h * 0.45f
        glow(c, cx, cy, h * (0.35f + 0.25f * pulse), hue(0.78f + 0.1f * sin(t * 0.3f), 0.8f, 1f), 0.45f + 0.4f * pulse)
        val f = min(w, h) * 0.9f
        paint.style = Paint.Style.STROKE
        for (k in 0 until 14) {
            val z = 1f - ((t * 0.35f + k / 14f) % 1f)
            val s = f * (0.04f / (z + 0.03f)) * (1f + 0.25f * pulse)
            paint.strokeWidth = 1.5f + 5f * (1f - z)
            paint.color = hue(0.75f + k * 0.03f, 0.7f, 1f, (255 * (1f - z) * 0.8f).toInt())
            c.drawRect(cx - s, cy - s * 1.4f, cx + s, cy + s * 1.4f, paint)
        }
        for (i in 0 until count) {
            val s = seeds[i]
            val speed = 0.12f + s[3] * 0.3f + pulse * 0.35f
            s[2] = (s[2] - dt * speed)
            if (s[2] <= 0.02f) { s[2] = 1f; s[0] = rnd.nextFloat(); s[1] = rnd.nextFloat() }
            val a = s[0] * 2f * PI.toFloat() + spin * 0.2f
            val radius = 0.15f + s[1] * 0.85f
            val z = s[2]
            val sx = cx + cos(a) * radius * f / z * 0.25f
            val sy = cy + sin(a) * radius * f / z * 0.25f
            val px = cx + cos(a) * radius * f * (1f / (z + 0.08f)) * 0.25f
            val py = cy + sin(a) * radius * f * (1f / (z + 0.08f)) * 0.25f
            paint.strokeWidth = (1f + (1f - z) * 3.5f) * (1f + 0.6f * pulse)
            paint.color = hue(0.5f + s[5] * 0.5f, 0.55f, 1f, (255 * (1f - z * 0.8f)).toInt())
            c.drawLine(px, py, sx, sy, paint)
        }
        paint.style = Paint.Style.FILL
    }

    // 1: a spiral galaxy tipped away from you, turning faster and swelling with the bass.
    private fun galaxy(c: Canvas, w: Float, h: Float, t: Float) {
        c.drawColor(Color.parseColor("#04030F"))
        val cx = w / 2f
        val cy = h * 0.42f
        val f = min(w, h * 0.7f) * 0.72f
        glow(c, cx, cy, f * (0.9f + 0.5f * pulse), Color.parseColor("#FFB347"), 0.35f + 0.35f * pulse)
        glow(c, cx, cy, f * 2.0f, Color.parseColor("#6A3DFF"), 0.25f)
        val tilt = 0.38f
        for (i in 0 until count) {
            val s = seeds[i]
            val arm = i % 3
            val dist = (0.08f + s[0] * s[0] * 0.95f)
            val a = arm * 2f * PI.toFloat() / 3f + dist * 7.5f + spin + (s[1] - 0.5f) * 0.5f
            val r = dist * f * (1f + 0.12f * pulse)
            val x = cos(a) * r
            val y = sin(a) * r * tilt
            val depth = 0.75f + 0.25f * sin(a)
            val size = (1.1f + s[4] * 2.6f) * depth * (1f + 1.1f * pulse * (1f - dist))
            paint.color = hue(0.62f - dist * 0.55f + s[5] * 0.08f, 0.55f, 1f, (140 + 115 * depth).toInt())
            c.drawCircle(cx + x, cy + y, size, paint)
        }
        // A few bright stars far away.
        for (i in 0 until 40) {
            val s = seeds[i]
            paint.color = Color.argb((60 + 195 * (0.5f + 0.5f * sin(t * (0.5f + s[2]) + s[3] * 9f))).toInt().coerceIn(0, 255), 255, 255, 255)
            c.drawCircle(s[0] * w, (0.5f + s[1] * 0.5f) * h, 0.8f + s[2] * 1.4f, paint)
        }
    }

    // 2: a neon floor in perspective, a big sun, and bars that rise from the floor with the music.
    private fun grid(c: Canvas, w: Float, h: Float, t: Float) {
        val horizon = h * 0.5f
        paint.shader = LinearGradient(0f, 0f, 0f, horizon, Color.parseColor("#12002E"), Color.parseColor("#7A1B6B"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, horizon, paint)
        paint.shader = null
        paint.color = Color.parseColor("#0A0016")
        c.drawRect(0f, horizon, w, h, paint)
        val sunR = w * (0.24f + 0.04f * pulse)
        paint.shader = LinearGradient(0f, horizon - sunR * 1.8f, 0f, horizon, Color.parseColor("#FFE45E"), Color.parseColor("#FF2E88"), Shader.TileMode.CLAMP)
        c.drawCircle(w / 2f, horizon - sunR * 0.8f, sunR, paint)
        paint.shader = null
        paint.color = Color.parseColor("#0A0016")
        for (k in 0 until 6) c.drawRect(0f, horizon - sunR * (0.9f - k * 0.17f), w, horizon - sunR * (0.9f - k * 0.17f) + 2f + k * 2f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        val vx = w / 2f
        for (k in -14..14) {
            paint.color = Color.argb(150 + (70 * pulse).toInt().coerceAtMost(105), 255, 61, 200)
            c.drawLine(vx + k * 6f, horizon, vx + k * w * 0.2f, h, paint)
        }
        for (k in 0 until 16) {
            val z = ((k / 16f) + t * 0.18f * (1f + pulse)) % 1f
            val y = horizon + (h - horizon) * z * z
            paint.color = Color.argb((90 + 150 * z).toInt().coerceIn(0, 255), 255, 61, 200)
            c.drawLine(0f, y, w, y, paint)
        }
        paint.style = Paint.Style.FILL
        // 3D bars standing on the floor, one for each piece of the spectrum.
        val bars = 48
        for (rank in 0 until 5) {
            val z = 0.2f + rank * 0.2f
            val y0 = horizon + (h - horizon) * z * z
            val bw = w / bars * (0.35f + z * 1.2f)
            for (i in 0 until bars step 1) {
                val level = if (SystemClock.uptimeMillis() - Spectrum.updated < 400) Spectrum.levels[i]
                else if (demo) (0.3f + 0.7f * abs(sin(t * 2f + i * 0.5f + rank))) * (0.4f + 0.6f * pulse) else 0f
                val x = (i + 0.5f) / bars * w
                val bh = level * h * 0.22f * z
                paint.color = hue(0.85f - i / bars.toFloat() * 0.4f, 0.8f, 1f, (70 + 130 * z).toInt())
                c.drawRect(x - bw / 2f, y0 - bh, x + bw / 2f, y0, paint)
            }
        }
    }

    // 3: diamonds fall toward you at different depths, spin, and pop when the bass hits.
    private fun crystals(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#0B0625"), Color.parseColor("#1D0B4A"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        glow(c, w / 2f, h * 0.4f, h * (0.4f + 0.2f * pulse), Color.parseColor("#8E5BFF"), 0.35f + 0.3f * pulse)
        val order = (0 until count).sortedBy { -seeds[it][2] }
        for (i in order) {
            val s = seeds[i]
            val z = 0.25f + s[2] * 0.85f
            val fall = (t * (0.04f + 0.08f * s[3]) / z + s[1]) % 1.2f - 0.1f
            val x = (s[0] * 1.2f - 0.1f) * w + 20f * sin(t * (0.4f + s[3]) + s[5] * 9f)
            val y = fall * h
            val size = (6f + 26f * s[4]) / z * 0.45f * (1f + 0.55f * pulse)
            val turn = (t * (0.6f + s[3]) + s[5] * 6f)
            val squash = abs(cos(turn))
            val alpha = (90 + 130 * (1f - z * 0.6f)).toInt()
            val base = hue(0.7f + s[5] * 0.25f, 0.55f, 1f, alpha)
            path.reset()
            path.moveTo(x, y - size)
            path.lineTo(x + size * (0.4f + 0.6f * squash), y)
            path.lineTo(x, y + size * 1.3f)
            path.lineTo(x - size * (0.4f + 0.6f * squash), y)
            path.close()
            paint.color = base
            c.drawPath(path, paint)
            // The lit half of the diamond gives it a sense of depth.
            path.reset()
            path.moveTo(x, y - size)
            path.lineTo(x + size * (0.4f + 0.6f * squash), y)
            path.lineTo(x, y)
            path.close()
            paint.color = Color.argb(alpha / 2, 255, 255, 255)
            c.drawPath(path, paint)
        }
    }

    // 4: glowing bubbles float up at different depths and swell with the beat, above rolling waves.
    private fun bubbles(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#02203A"), Color.parseColor("#005F8C"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val order = (0 until count).sortedBy { -seeds[it][2] }
        for (i in order) {
            val s = seeds[i]
            val z = 0.3f + s[2] * 0.8f
            val rise = 1.1f - ((t * (0.03f + 0.06f * s[3]) / z + s[1]) % 1.2f)
            val x = s[0] * w + 26f * sin(t * (0.5f + s[3]) + s[5] * 9f) / z
            val y = rise * h
            val r = (5f + 22f * s[4]) / z * 0.5f * (1f + 0.5f * pulse)
            val a = (60 + 120 * (1f - z * 0.5f)).toInt()
            paint.style = Paint.Style.FILL
            paint.color = hue(0.5f + s[5] * 0.12f, 0.45f, 1f, a / 3)
            c.drawCircle(x, y, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f
            paint.color = hue(0.5f + s[5] * 0.12f, 0.3f, 1f, a)
            c.drawCircle(x, y, r, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(a, 255, 255, 255)
            c.drawCircle(x - r * 0.35f, y - r * 0.35f, r * 0.2f, paint)
        }
        paint.style = Paint.Style.FILL
        for (k in 0 until 4) {
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            while (x <= w + 14f) {
                path.lineTo(x, h * (0.8f + k * 0.05f) - (10f + 14f * pulse) * sin(x / w * 6f + t * (0.9f + k * 0.3f) + k * 2f))
                x += 14f
            }
            path.lineTo(w, h)
            path.close()
            paint.color = Color.argb(48, 130, 230, 255)
            c.drawPath(path, paint)
        }
    }

    // 5: embers swirl upward around a hot glow that flares with the bass.
    private fun embers(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#0C0204"), Color.parseColor("#4A0E06"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        glow(c, w / 2f, h * 1.02f, h * (0.5f + 0.25f * pulse), Color.parseColor("#FF5A1F"), 0.55f + 0.4f * pulse)
        glow(c, w / 2f, h * 1.05f, h * (0.28f + 0.15f * pulse), Color.parseColor("#FFD36B"), 0.55f)
        val order = (0 until count).sortedBy { -seeds[it][2] }
        for (i in order) {
            val s = seeds[i]
            val z = 0.35f + s[2] * 0.75f
            val rise = 1.05f - ((t * (0.05f + 0.1f * s[3] + 0.08f * pulse) / z + s[1]) % 1.15f)
            val swirl = sin(t * (0.6f + s[3] * 1.2f) + s[5] * 12f) * (30f + 60f * rise)
            val x = w / 2f + (s[0] - 0.5f) * w * 1.1f * (0.4f + rise * 0.6f) + swirl / z * 0.6f
            val y = rise * h
            val r = (1.2f + 4.2f * s[4]) / z * (1f + 0.9f * pulse) * (0.5f + 0.5f * (1f - rise + 0.2f))
            paint.color = hue(0.02f + 0.1f * (1f - rise) + s[5] * 0.03f, 0.85f, 1f, (230 * (0.3f + 0.7f * (1f - rise * 0.6f))).toInt())
            c.drawCircle(x, y, r, paint)
        }
    }

    // 6: rose petals drift down in a slow swirl, and the whole shower jumps on every beat.
    private fun petals(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#2A0614"), Color.parseColor("#7A1230"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        glow(c, w / 2f, h * 0.38f, h * (0.38f + 0.16f * pulse), Color.parseColor("#FF6B8B"), 0.35f + 0.3f * pulse)
        val order = (0 until count).sortedBy { -seeds[it][2] }
        for (i in order) {
            val s = seeds[i]
            val z = 0.3f + s[2] * 0.8f
            val fall = ((t * (0.04f + 0.07f * s[3]) * (1f + 0.5f * pulse) / z + s[1]) % 1.2f) - 0.1f
            val x = s[0] * w + sin(t * (0.5f + s[3]) + s[5] * 9f) * 34f / z
            val y = fall * h
            val size = (3f + 8f * s[4]) / z * 0.5f * (1f + 0.4f * pulse)
            val turn = t * (0.8f + s[3] * 1.4f) + s[5] * 6f
            val squash = 0.35f + 0.65f * abs(cos(turn))
            c.save()
            c.rotate(sin(turn * 0.7f) * 50f, x, y)
            paint.color = hue(0.97f + s[5] * 0.04f, 0.7f, 1f - 0.3f * z, (110 + 120 * (1f - z * 0.5f)).toInt())
            c.drawOval(x - size * squash, y - size * 1.2f, x + size * squash, y + size * 1.2f, paint)
            paint.color = Color.argb(70, 255, 220, 230)
            c.drawOval(x - size * squash * 0.4f, y - size * 0.9f, x + size * squash * 0.1f, y, paint)
            c.restore()
        }
    }

    // 7: a big music note made of dots; the dots drift away from it and snap back on the beat.
    private fun noteDots(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#0B0620"), Color.parseColor("#3A0F4F"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val cx = w / 2f
        val cy = h * 0.42f
        val u = min(w, h) * 0.34f * (1f + 0.12f * pulse)
        glow(c, cx, cy, u * 2.2f, Color.parseColor("#C04BFF"), 0.3f + 0.3f * pulse)
        for (i in 0 until count) {
            val s = seeds[i]
            // Where this dot lives on the note: the round head, the stem, or the flag.
            val part = i % 3
            val p = s[0]
            var nx: Float
            var ny: Float
            when (part) {
                // The round head, tilted a little.
                0 -> {
                    val a = p * 2f * PI.toFloat()
                    val r = sqrt(s[1])
                    val hx = cos(a) * 0.3f * r
                    val hy = sin(a) * 0.2f * r
                    nx = -0.3f + hx * 0.94f - hy * 0.34f
                    ny = 0.6f + hx * 0.34f + hy * 0.94f
                }
                // The straight stem rising from the right edge of the head.
                1 -> { nx = -0.03f + (s[1] - 0.5f) * 0.05f; ny = 0.55f - p * 1.5f }
                // The flag curling out at the top of the stem.
                else -> { nx = 0f + p * 0.5f + (s[1] - 0.5f) * 0.05f; ny = -0.95f + p * 0.5f + sin(p * 3.1f) * 0.18f }
            }
            val drift = (0.006f + 0.02f * s[3]) * (1f + 4f * pulse)
            val x = cx + (nx + sin(t * (0.6f + s[3]) + s[5] * 9f) * drift) * u
            val y = cy + (ny + cos(t * (0.5f + s[3]) + s[5] * 7f) * drift) * u
            paint.color = hue(0.78f + s[5] * 0.2f, 0.55f, 1f, 235)
            c.drawCircle(x, y, (1.6f + 1.8f * s[4]) * (1f + 0.7f * pulse), paint)
        }
    }

    // 8: soft coloured clouds of smoke drift over each other and puff out on every beat.
    private fun smoke(c: Canvas, w: Float, h: Float, t: Float) {
        c.drawColor(Color.parseColor("#0A0A18"))
        for (k in 0 until 7) {
            val a = t * (0.12f + k * 0.03f) + k * 1.9f
            val x = w * (0.5f + 0.38f * sin(a))
            val y = h * (0.4f + 0.22f * cos(a * 1.3f + k)) + h * 0.12f * (k % 3)
            glow(c, x, y, min(w, h) * (0.8f + 0.2f * pulse + 0.05f * k), hue(0.05f + k * 0.14f, 0.8f, 1f), 0.75f + 0.25f * pulse)
        }
        for (i in 0 until count) {
            val s = seeds[i]
            val rise = 1.1f - ((t * (0.02f + 0.05f * s[3]) + s[1]) % 1.2f)
            val x = s[0] * w + sin(t * (0.3f + s[3]) + s[5] * 9f) * 30f
            paint.color = Color.argb((50 + 90 * s[4]).toInt(), 255, 255, 255)
            c.drawCircle(x, rise * h, (1.5f + 3.5f * s[4]) * (1f + 0.7f * pulse), paint)
        }
    }

    // 9: curved ribbons of light sweep across the screen and flash brighter on the beat.
    private fun streaks(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#12020F"), Color.parseColor("#3A0630"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until 26) {
            val s = seeds[k]
            val phase = t * (0.15f + s[3] * 0.25f) + s[1] * 6f
            val spread = (s[0] - 0.5f) * w * 1.3f
            path.reset()
            path.moveTo(w * 0.1f + spread * 0.2f, h * 1.05f)
            path.cubicTo(w * (0.1f + 0.6f * s[2]) + sin(phase) * 40f, h * 0.7f,
                w * (0.9f - 0.5f * s[4]) + cos(phase) * 40f, h * 0.35f,
                w * 0.5f + spread + sin(phase * 0.7f) * 60f, -h * 0.05f)
            val a = (80 + 120 * s[5] + 55 * pulse).toInt().coerceIn(0, 255)
            paint.strokeWidth = (2f + 7f * s[4]) * (1f + 0.8f * pulse)
            paint.color = hue(0.9f + s[5] * 0.1f, 0.55f, 1f, a / 3)
            c.drawPath(path, paint)
            paint.strokeWidth = 1.5f + 2f * s[4]
            paint.color = hue(0.92f + s[5] * 0.08f, 0.35f, 1f, a)
            c.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
    }

    // 10: fireflies float over a green glow, and they flare in size when the bass hits.
    private fun garden(c: Canvas, w: Float, h: Float, t: Float) {
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#031208"), Color.parseColor("#0C4A2A"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        glow(c, w / 2f, h * 0.45f, h * (0.4f + 0.15f * pulse), Color.parseColor("#4CFF9A"), 0.3f + 0.3f * pulse)
        // Grass blades at the bottom sway with the music.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        for (i in 0 until 60) {
            val x = i / 59f * w
            val base = h * 1.0f
            val tall = h * (0.06f + 0.05f * abs(sin(i * 1.7f))) * (1f + 0.5f * pulse)
            val sway = sin(t * 1.2f + i * 0.6f) * 12f
            path.reset()
            path.moveTo(x, base)
            path.quadTo(x + sway * 0.4f, base - tall * 0.6f, x + sway, base - tall)
            paint.color = Color.argb(150, 40, 200, 110)
            c.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        val order = (0 until count).sortedBy { -seeds[it][2] }
        for (i in order) {
            val s = seeds[i]
            val z = 0.35f + s[2] * 0.75f
            val x = s[0] * w + sin(t * (0.3f + s[3]) + s[5] * 9f) * 40f / z
            val y = ((s[1] + sin(t * (0.2f + s[3] * 0.4f) + s[5] * 5f) * 0.06f) % 1f) * h * 0.9f
            val blink = 0.4f + 0.6f * abs(sin(t * (0.8f + s[3] * 1.5f) + s[5] * 12f))
            val r = (1.6f + 3.4f * s[4]) / z * 0.7f * (1f + 0.9f * pulse)
            glow(c, x, y, r * 4f, Color.parseColor("#C8FF7A"), 0.25f * blink)
            paint.color = Color.argb((255 * blink).toInt().coerceIn(0, 255), 235, 255, 170)
            c.drawCircle(x, y, r, paint)
        }
    }

    companion object {
        val NAMES = listOf("Warp Tunnel", "Galaxy Spiral", "Neon Grid", "Crystal Rain", "Ocean Bubbles", "Fire Storm",
            "Rose Petals", "Music Note", "Colour Smoke", "Light Streaks", "Firefly Garden")
    }
}
