package com.dsnox.aurix

import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.text.DateFormat
import java.util.Date

class ThemesActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        build()
    }

    private fun preview(theme: AppTheme) = FrameLayout(this).apply {
        background = Themes.background(theme)
        setPadding(dp(16), dp(16), dp(16), dp(16))
        addView(label("▶  ${theme.name}\n━━━━━━●──────", 15f, theme.accent).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { setColor(theme.card); cornerRadius = dp(12).toFloat() }
        })
    }

    private fun build() {
        val wallet = Wallet(this)
        val content = column()
        content.addView(title("Themes"))
        content.addView(note("${wallet.balance()} coins. Theme dabakar preview dekho."))
        Themes.all.groupBy { it.category }.forEach { (category, themes) ->
            content.addView(note(category))
            themes.forEach { theme ->
                val state = when {
                    theme.id == Themes.current.id -> "Lagi hui hai"
                    theme.price == 0 -> "Free"
                    wallet.owns(theme.id) -> "Kharidi hui"
                    else -> "${theme.price} coins"
                }
                content.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(preview(theme))
                    addView(TextView(context).apply { text = state; setTextColor(MUTED); gravity = Gravity.END })
                    setPadding(0, dp(6), 0, dp(6))
                    // The preview label must not swallow the tap.
                    setOnClickListener { open(theme) }
                })
            }
        }
        content.addView(button("Default theme par reset") {
            Themes.apply(this, Themes.all[0])
            build()
        })
        content.addView(button("Kharidi ki history") {
            val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            val lines = wallet.history().filter { it.note.startsWith("theme:") }.reversed().joinToString("\n") {
                "${it.note.removePrefix("theme:")}  ${-it.amount} coins  ${format.format(Date(it.time))}"
            }
            AlertDialog.Builder(this).setTitle("Kharidi hui themes")
                .setMessage(lines.ifEmpty { "Abhi koi nahi" }).setPositiveButton("OK", null).show()
        })
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }

    private fun open(theme: AppTheme) {
        val wallet = Wallet(this)
        val owned = theme.price == 0 || wallet.owns(theme.id)
        AlertDialog.Builder(this).setTitle(theme.name).setView(preview(theme).apply { minimumHeight = dp(220) })
            .setPositiveButton(if (owned) "Lagao" else "Kharido (${theme.price})") { _, _ ->
                if (owned || wallet.buyTheme(theme.id, theme.price)) {
                    Themes.apply(this, theme)
                    build()
                } else message("Coins kam hain. Coins screen par ad dekh kar coins lo.")
            }.setNegativeButton("Band karo", null).show()
    }
}
