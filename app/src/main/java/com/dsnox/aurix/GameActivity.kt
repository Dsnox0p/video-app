package com.dsnox.aurix

import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import kotlin.math.abs
import kotlin.random.Random

/** 2048: swipe to slide the tiles and join equal numbers. */
class GameActivity : ComponentActivity() {
    private var board = IntArray(16)
    private var score = 0
    private val cells = mutableListOf<TextView>()
    private var status: TextView? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val content = column()
        page.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(bottomBar(2))
        if (!Prefs(this).on("games")) {
            content.addView(note("Games band hain. Me → Settings se chalu karo."))
            themed(page)
            return
        }
        content.addView(title("2048"))
        status = note("").also { content.addView(it) }
        val size = (resources.displayMetrics.widthPixels - dp(56)) / 4
        repeat(4) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
            repeat(4) {
                val cell = label("", 24f).apply { gravity = Gravity.CENTER }
                cells += cell
                row.addView(cell, LinearLayout.LayoutParams(size, size).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            content.addView(row)
        }
        content.addView(button("Naya game") { restart() })
        themed(page)

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
                val direction = if (abs(vx) > abs(vy)) (if (vx < 0) 0 else 1) else (if (vy < 0) 2 else 3)
                move(direction)
                return true
            }
        })
        content.setOnTouchListener { _, e -> detector.onTouchEvent(e) }

        val saved = state?.getIntArray("board")
        if (saved != null) {
            board = saved
            score = state.getInt("score")
            draw()
        } else restart()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putIntArray("board", board)
        out.putInt("score", score)
    }

    private fun restart() {
        board = IntArray(16)
        score = 0
        spawn()
        spawn()
        draw()
    }

    private fun spawn() {
        val free = board.indices.filter { board[it] == 0 }
        if (free.isNotEmpty()) board[free.random()] = if (Random.nextInt(10) == 0) 4 else 2
    }

    private fun move(direction: Int) {
        val (next, gained) = Logic.slide(board, direction)
        if (next.contentEquals(board)) return
        board = next
        score += gained
        spawn()
        draw()
    }

    private fun draw() {
        cells.forEachIndexed { i, cell ->
            cell.text = if (board[i] == 0) "" else board[i].toString()
            cell.background = rounded(if (board[i] == 0) CARD else blend(board[i]), 10)
        }
        val over = (0..3).all { Logic.slide(board, it).first.contentEquals(board) }
        status?.text = if (over) "Game over. Score $score" else "Score $score"
    }

    private fun blend(value: Int): Int {
        val level = Integer.numberOfTrailingZeros(value).coerceAtMost(11)
        return android.animation.ArgbEvaluator().evaluate(level / 11f, CARD, ACCENT) as Int
    }
}
