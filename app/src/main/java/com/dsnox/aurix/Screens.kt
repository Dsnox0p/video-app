package com.dsnox.aurix

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast

val TEXT = Color.WHITE

/** Small building blocks shared by the simple screens. */
fun Activity.themed(root: View) {
    val theme = Themes.current
    window.statusBarColor = theme.bg
    window.navigationBarColor = theme.bg
    root.background = Themes.background(theme)
    setContentView(root)
}

fun Activity.column() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(12), dp(8), dp(12), dp(16))
}

fun Activity.title(text: String) = label(text, 22f).apply { setPadding(dp(4), dp(8), dp(4), dp(10)) }

fun Activity.note(text: String) = label(text, 13f, MUTED).apply { setPadding(dp(4), dp(4), dp(4), dp(10)) }

fun Activity.button(text: String, click: () -> Unit) = label(text, 15f).apply {
    gravity = Gravity.CENTER_VERTICAL
    minHeight = dp(52)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    background = rounded(CARD, 14)
    setOnClickListener { click() }
    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5), 0, dp(5)) }
}

fun Activity.message(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
