package com.dsnox.aurix

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

class AppTheme(
    val id: String, val name: String, val category: String, val price: Int,
    val bg: Int, val bg2: Int, val card: Int, val accent: Int, val animated: Boolean = false,
)

object Themes {
    private fun t(id: String, name: String, category: String, price: Int, bg: String, bg2: String,
                  card: String, accent: String, animated: Boolean = false) =
        AppTheme(id, name, category, price, Color.parseColor(bg), Color.parseColor(bg2),
            Color.parseColor(card), Color.parseColor(accent), animated)

    val all = listOf(
        t("nova", "Nova", "Basic", 0, "#0F0F10", "#0F0F10", "#1C1C1F", "#2ECC71"),
        t("starry", "Starry Sky", "Wallpaper", Config.BASIC_PRICE, "#050B24", "#1B3A8A", "#101A3D", "#6FA8FF"),
        t("crystal", "Crystal Purple", "Wallpaper", Config.BASIC_PRICE, "#1A0B2E", "#7B2FF7", "#2A1450", "#C58BFF"),
        t("desert", "Colorful Desert", "Wallpaper", Config.BASIC_PRICE, "#2B0F05", "#E8602C", "#4A1E0C", "#FFB36B"),
        t("sapphire", "Sapphire", "Wallpaper", Config.BASIC_PRICE, "#041A2E", "#0E5DB5", "#0C2D4D", "#4FC3FF"),
        t("diwali", "Diwali", "Animated", Config.ANIMATED_PRICE, "#1A0A00", "#FF9F1C", "#3A1B05", "#FFD166", true),
        t("midnight", "Midnight", "Basic", 0, "#0E0B1A", "#0E0B1A", "#1B1630", "#8B7CFF"),
        t("black", "Pure Black", "Basic", 0, "#000000", "#000000", "#16161A", "#7DA2FF"),
        t("ocean", "Ocean", "Basic", 0, "#06141F", "#0B2233", "#12293A", "#35C6F4"),
        t("forest", "Forest", "Basic", Config.BASIC_PRICE, "#07150F", "#102A1E", "#16301F", "#4ADE9A"),
        t("rose", "Rose", "Basic", Config.BASIC_PRICE, "#1A0A12", "#2C1020", "#34182A", "#FF7AAE"),
        t("aurora", "Aurora", "Animated", Config.ANIMATED_PRICE, "#07101F", "#2A1055", "#1D1840", "#5EF2D0", true),
        t("sunset", "Sunset", "Animated", Config.ANIMATED_PRICE, "#1A0B1E", "#5A1E2E", "#33152C", "#FFAA5C", true),
        t("nebula", "Nebula", "Animated", Config.ANIMATED_PRICE, "#08061C", "#47106B", "#241446", "#E58BFF", true),
        t("gold", "Gold skin", "Player skin", Config.BASIC_PRICE, "#100E08", "#241C08", "#2A2412", "#FFC845"),
        t("neon", "Neon skin", "Player skin", Config.BASIC_PRICE, "#050B0A", "#0A1D1A", "#10241F", "#39FF88"),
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

    fun background(theme: AppTheme): Drawable =
        if (theme.animated) MovingGradient(theme.bg, theme.bg2)
        else if (theme.bg == theme.bg2) ColorDrawable(theme.bg)
        else MovingGradient(theme.bg, theme.bg2, false)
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

/** Soft wallpaper picture for theme cards and previews: a gradient with a scatter of glowing dots. */
class WallpaperArt(private val a: Int, private val b: Int, private val seed: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        paint.shader = LinearGradient(0f, 0f, w * 0.6f, h, a, b, Shader.TileMode.CLAMP)
        canvas.drawRect(bounds, paint)
        paint.shader = null
        val random = java.util.Random(seed.toLong())
        repeat(16) {
            paint.color = Color.argb(18 + random.nextInt(40), 255, 255, 255)
            canvas.drawCircle(w * random.nextFloat(), h * random.nextFloat(), 4f + random.nextFloat() * w * 0.16f, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }
    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
