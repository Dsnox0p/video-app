package com.dsnox.aurix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * A ruler that slides under a fixed green marker: drag it to change the playback speed in steps of
 * 0.05, from 0.25x to 4x. The value is kept as a whole number of steps so no rounding errors build up.
 */
class SpeedRuler(context: Context, private val onChange: (Float) -> Unit) : View(context) {
    companion object {
        const val STEPS_PER_UNIT = 20
        const val MIN_STEP = 5   // 0.25x
        const val MAX_STEP = 80  // 4.0x
        fun toSpeed(step: Int) = step / STEPS_PER_UNIT.toFloat()
        fun toStep(speed: Float) = (speed * STEPS_PER_UNIT).roundToInt().coerceIn(MIN_STEP, MAX_STEP)
    }

    private var step = STEPS_PER_UNIT
    private val perStep = context.dp(9).toFloat()
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = context.dp(1).toFloat() }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = context.dp(3).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = context.dp(13).toFloat()
        color = Color.WHITE
    }
    private var downX = 0f
    private var downStep = 0

    val speed get() = toSpeed(step)

    /** Moves the ruler without telling the player (it already knows). */
    fun setSpeed(value: Float) {
        step = toStep(value)
        invalidate()
    }

    /** One step slower (-1) or faster (+1); tells the player. */
    fun nudge(by: Int) = move(step + by)

    private fun move(to: Int) {
        val next = to.coerceIn(MIN_STEP, MAX_STEP)
        if (next == step) return
        step = next
        invalidate()
        onChange(toSpeed(next))
    }

    override fun onDraw(canvas: Canvas) {
        val centre = width / 2f
        val reach = (centre / perStep).toInt() + 1
        val first = (step - reach).coerceAtLeast(MIN_STEP)
        val last = (step + reach).coerceAtMost(MAX_STEP)
        for (t in first..last) {
            val x = centre + (t - step) * perStep
            val whole = t % STEPS_PER_UNIT == 0
            val half = t % (STEPS_PER_UNIT / 2) == 0
            val h = context.dp(if (whole) 26 else if (half) 20 else 13).toFloat()
            tick.color = if (half) Color.WHITE else Color.argb(150, 255, 255, 255)
            canvas.drawLine(x, 0f, x, h, tick)
            if (whole) canvas.drawText("${t / STEPS_PER_UNIT}.0 X", x, h + context.dp(17), text)
        }
        marker.color = ACCENT
        canvas.drawLine(centre, 0f, centre, context.dp(30).toFloat(), marker)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downStep = step
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            // Dragging left slides the ruler left, which raises the speed.
            MotionEvent.ACTION_MOVE -> move(downStep + ((downX - e.x) / perStep).roundToInt())
        }
        return true
    }
}
