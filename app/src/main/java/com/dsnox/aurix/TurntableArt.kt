package com.dsnox.aurix

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.io.ByteArrayOutputStream

/**
 * The picture shown on the lock screen and in the notification: a record on a rose-gold turntable.
 * Android draws the card around it; this is only the picture inside.
 */
object TurntableArt {
    const val SIZE = 512

    fun draw(): Bitmap {
        val b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = SIZE.toFloat()
        p.shader = LinearGradient(0f, 0f, s, s, Color.parseColor("#2E1B26"), Color.parseColor("#0F080D"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s, s, p)
        // The plate.
        p.shader = LinearGradient(0f, 0f, s, s, intArrayOf(Color.parseColor("#F4D3D5"), Color.parseColor("#B9868E"), Color.parseColor("#EBC4C7")),
            null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(26f, 26f, s - 26f, s - 26f), 64f, 64f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = Color.parseColor("#66FFFFFF")
        c.drawRoundRect(RectF(30f, 30f, s - 30f, s - 30f), 60f, 60f, p)
        p.style = Paint.Style.FILL
        // The record and its grooves.
        val cx = 232f
        val cy = 276f
        p.color = Color.parseColor("#33000000")
        c.drawCircle(cx + 6f, cy + 10f, 186f, p)
        // A gradient is dimmed by the paint's own alpha, so it goes back to full first.
        p.alpha = 255
        p.shader = RadialGradient(cx, cy, 186f, Color.parseColor("#2A2A2E"), Color.parseColor("#050506"), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, 184f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f
        var r = 70f
        while (r < 178f) {
            p.color = Color.argb(if ((r.toInt() / 7) % 3 == 0) 60 else 28, 255, 255, 255)
            c.drawCircle(cx, cy, r, p)
            r += 7f
        }
        p.style = Paint.Style.FILL
        // A soft shine across the record.
        p.color = Color.argb(26, 255, 255, 255)
        c.drawArc(RectF(cx - 184f, cy - 184f, cx + 184f, cy + 184f), -60f, 40f, true, p)
        c.drawArc(RectF(cx - 184f, cy - 184f, cx + 184f, cy + 184f), 120f, 40f, true, p)
        // The label and the hole.
        p.alpha = 255
        p.shader = LinearGradient(cx - 60f, cy - 60f, cx + 60f, cy + 60f, Color.parseColor("#FF7AA0"), Color.parseColor("#E8365D"), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, 62f, p)
        p.shader = null
        p.color = Color.parseColor("#1A1013")
        c.drawCircle(cx, cy, 8f, p)
        // The arm.
        val px = 420f
        val py = 96f
        p.color = Color.parseColor("#8E8E94")
        c.drawCircle(px, py, 34f, p)
        p.color = Color.parseColor("#D9D9DE")
        c.drawCircle(px - 4f, py - 4f, 24f, p)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 12f
        p.color = Color.parseColor("#C9C9CF")
        c.drawLine(px, py, 330f, 330f, p)
        p.strokeWidth = 4f
        p.color = Color.parseColor("#80FFFFFF")
        c.drawLine(px - 3f, py - 3f, 327f, 327f, p)
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#4A4A50")
        c.save()
        c.rotate(-22f, 330f, 330f)
        c.drawRoundRect(RectF(312f, 322f, 350f, 366f), 8f, 8f, p)
        c.restore()
        return b
    }

    /** The picture as PNG bytes, made once. */
    val png: ByteArray by lazy {
        ByteArrayOutputStream().also { draw().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
