package com.dsnox.aurix

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin

/** Points that make up the shape of an icon, each as a position from 0 to 1 inside the icon. */
object IconPoints {
    fun of(context: Context, res: Int, max: Int = 70): List<FloatArray> {
        val size = 56
        val drawable = context.getDrawable(res) ?: return emptyList()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        val all = ArrayList<FloatArray>()
        for (y in 0 until size step 2) for (x in 0 until size step 2) {
            if ((bitmap.getPixel(x, y) ushr 24) > 110) all += floatArrayOf(x / size.toFloat(), y / size.toFloat())
        }
        bitmap.recycle()
        if (all.size <= max) return all
        val rnd = java.util.Random(5)
        all.shuffle(rnd)
        return all.take(max)
    }
}

/**
 * Draws the "particle gather" tab change: the icon that was selected bursts into small dots which fly
 * over to the new tab and gather there into the new icon.
 */
class ParticleLayer(context: Context, private val tabs: Int) : View(context) {
    private class Dot(val sx: Float, val sy: Float, val ex: Float, val ey: Float, val arc: Float, val delay: Float, val size: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dots = emptyList<Dot>()
    private var started = 0L
    private var running = false
    private var done: (() -> Unit)? = null

    /** 0 to 1 while the dots travel. */
    var progress = 0f
        private set

    /** Takes the width of the bar and its height, but never asks for height of its own. */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val exact = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
        setMeasuredDimension(getDefaultSize(0, widthSpec), if (exact) MeasureSpec.getSize(heightSpec) else 0)
    }

    private fun cx(index: Int) = (index + 0.5f) * width / tabs
    private fun cy() = context.dp(24).toFloat()

    fun play(from: Int, to: Int, fromPoints: List<FloatArray>, toPoints: List<FloatArray>, finished: () -> Unit) {
        val icon = context.dp(28).toFloat()
        val rnd = java.util.Random(9)
        val count = maxOf(fromPoints.size, toPoints.size).coerceAtLeast(1)
        dots = List(count) { i ->
            val a = fromPoints.getOrNull(i % fromPoints.size.coerceAtLeast(1)) ?: floatArrayOf(0.5f, 0.5f)
            val b = toPoints.getOrNull(i % toPoints.size.coerceAtLeast(1)) ?: floatArrayOf(0.5f, 0.5f)
            Dot(cx(from) - icon / 2 + a[0] * icon, cy() - icon / 2 + a[1] * icon,
                cx(to) - icon / 2 + b[0] * icon, cy() - icon / 2 + b[1] * icon,
                (rnd.nextFloat() - 0.5f) * context.dp(34), rnd.nextFloat() * 0.3f, context.dp(1) + rnd.nextFloat() * context.dp(1))
        }
        started = SystemClock.uptimeMillis()
        running = true
        done = finished
        visibility = VISIBLE
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (!running) return
        val p = ((SystemClock.uptimeMillis() - started) / DURATION.toFloat()).coerceIn(0f, 1f)
        progress = p
        paint.color = ACCENT
        for (d in dots) {
            val q = ((p - d.delay) / 0.7f).coerceIn(0f, 1f)
            val e = q * q * (3f - 2f * q)
            val lift = sin(PI * e).toFloat() * d.arc
            c.drawCircle(d.sx + (d.ex - d.sx) * e, d.sy + (d.ey - d.sy) * e - lift, d.size, paint)
        }
        if (p >= 1f) {
            running = false
            done?.invoke()
            done = null
        } else postInvalidateOnAnimation()
    }

    companion object {
        const val DURATION = 500L
    }
}

private fun Activity.tabIcon(icon: Int, color: Int) = ImageView(this).apply {
    setImageResource(icon)
    imageTintList = ColorStateList.valueOf(color)
}

/** Bottom bar shared by the five main screens. Changing tab plays the particle animation first. */
fun Activity.bottomBar(current: Int): FrameLayout {
    val tabs = listOf(
        Triple("VIDEO", R.drawable.ic_nav_video, MainActivity::class.java),
        Triple("MUSIC", R.drawable.ic_nav_music, MusicActivity::class.java),
        Triple("GAME", R.drawable.ic_nav_game, GameActivity::class.java),
        Triple("DOWNLOAD", R.drawable.ic_nav_download, DownloadsActivity::class.java),
        Triple("ME", R.drawable.ic_nav_me, MeActivity::class.java),
    )
    val bar = FrameLayout(this)
    bar.setBackgroundColor(CARD)
    bar.clipChildren = false
    val row = LinearLayout(this)
    val icons = ArrayList<ImageView>()
    val labels = ArrayList<TextView>()
    val layer = ParticleLayer(this, tabs.size).apply { visibility = View.INVISIBLE }
    var busy = false

    fun paintTabs(selected: Int) {
        icons.forEachIndexed { i, icon ->
            icon.alpha = 1f
            icon.imageTintList = ColorStateList.valueOf(if (i == selected) ACCENT else MUTED)
        }
        labels.forEachIndexed { i, text -> text.setTextColor(if (i == selected) ACCENT else MUTED) }
    }

    tabs.forEachIndexed { i, (name, icon, screen) ->
        val picture = tabIcon(icon, if (i == current) ACCENT else MUTED)
        val text = label(name, 11f, if (i == current) ACCENT else MUTED).apply { gravity = Gravity.CENTER }
        icons += picture
        labels += text
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            contentDescription = name
            addView(picture, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(text)
            setOnClickListener {
                if (i == current || busy) return@setOnClickListener
                busy = true
                // The old icon breaks apart; the new one stays hidden until the dots have gathered.
                val old = icons[current]
                old.alpha = 0f
                icons[i].alpha = 0f
                labels.forEachIndexed { k, t -> t.setTextColor(if (k == i) ACCENT else MUTED) }
                layer.play(current, i, IconPoints.of(context, tabs[current].second), IconPoints.of(context, icon)) {
                    startActivity(Intent(context, screen).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                    // The screen behind keeps its own look for when the person comes back to it.
                    paintTabs(current)
                    layer.visibility = View.INVISIBLE
                    busy = false
                }
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }
    bar.addView(row, FrameLayout.LayoutParams(-1, -2))
    bar.addView(layer, FrameLayout.LayoutParams(-1, -1))
    return bar
}
