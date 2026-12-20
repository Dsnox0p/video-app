package com.dsnox.aurix

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.widget.ImageView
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

/** Screen heading with a back arrow. */
fun Activity.title(text: String) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(0, dp(4), 0, dp(10))
    addView(iconButton(R.drawable.ic_back, "Back") { finish() })
    addView(label(text, 22f).apply {
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(8), 0, 0, 0)
    })
}

fun Context.iconButton(icon: Int, description: String, click: () -> Unit) = ImageView(this).apply {
    setImageResource(icon)
    scaleType = ImageView.ScaleType.CENTER
    contentDescription = description
    minimumWidth = dp(48)
    minimumHeight = dp(48)
    setOnClickListener { click() }
}

fun Activity.note(text: String) = label(text, 13f, MUTED).apply { setPadding(dp(4), dp(4), dp(4), dp(10)) }

fun Activity.button(text: String, click: () -> Unit) = label(text, 15f).apply {
    gravity = Gravity.CENTER_VERTICAL
    minHeight = dp(52)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    background = rounded(CARD, 14)
    setOnClickListener { click() }
    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5), 0, dp(5)) }
}

fun Activity.message(text: String) = Toast.makeText(applicationContext, I18n.tr(text), Toast.LENGTH_LONG).show()

/** A settings-style row: icon, name, optional second line and a trailing view (arrow by default). */
fun Activity.row(icon: Int, name: String, sub: String? = null, trailing: android.view.View? = null,
                 click: (() -> Unit)? = null) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(64)
    setPadding(dp(8), dp(8), dp(8), dp(8))
    addView(ImageView(context).apply {
        setImageResource(icon)
        imageTintList = android.content.res.ColorStateList.valueOf(TEXT)
    }, LinearLayout.LayoutParams(dp(26), dp(26)))
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), 0, dp(8), 0)
        addView(context.label(name, 17f))
        if (sub != null) addView(context.label(sub, 12f, MUTED))
    }, LinearLayout.LayoutParams(0, -2, 1f))
    addView(trailing ?: context.label("›", 24f, MUTED))
    if (click != null) setOnClickListener { click() }
}
