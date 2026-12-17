package com.dsnox.aurix

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Outline
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.os.Bundle
import androidx.activity.ComponentActivity
import java.text.DateFormat
import java.util.Date

class ThemesActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        build()
    }

    private fun art(theme: AppTheme) =
        WallpaperArt(theme.bg, if (theme.bg == theme.bg2) theme.card else theme.bg2, theme.id.hashCode())

    private fun rounded(view: View, radius: Int) = view.apply {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, dp(radius).toFloat())
            }
        }
        clipToOutline = true
    }

    private fun stateOf(theme: AppTheme, wallet: Wallet) = when {
        theme.id == Themes.current.id -> "Lagi hui hai"
        theme.price == 0 -> "Free"
        wallet.owns(theme.id) -> "Kharidi hui"
        else -> "${theme.price} coins"
    }

    private fun card(theme: AppTheme, wallet: Wallet, height: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(10))
        addView(rounded(FrameLayout(context).apply {
            background = art(theme)
            addView(label(if (theme.animated) "▶ animated" else "", 11f).apply {
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        }, 14), LinearLayout.LayoutParams(-1, dp(height)))
        addView(label(theme.name, 15f).apply { setPadding(dp(4), dp(8), 0, 0) })
        addView(label(stateOf(theme, wallet), 12f, MUTED).apply { setPadding(dp(4), 0, 0, 0) })
        setOnClickListener { open(theme) }
    }

    private fun build() {
        val wallet = Wallet(this)
        val content = column()
        content.addView(title("Theme"))
        content.addView(note("${wallet.balance()} coins. Theme dabakar preview dekho."))
        var tall = false
        Themes.all.chunked(2).forEach { pair ->
            val line = LinearLayout(this)
            pair.forEachIndexed { i, theme ->
                val big = (i == 0) == tall
                line.addView(card(theme, wallet, if (big) 250 else 190), LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (pair.size == 1) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            tall = !tall
            content.addView(line)
        }
        content.addView(button("Default theme par reset") {
            Themes.apply(this, Themes.all.first { it.id == "nova" })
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

    /** A small picture of the app in this theme. */
    private fun mock(theme: AppTheme) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = art(theme)
        setPadding(dp(12), dp(14), dp(12), dp(0))
        addView(label("NOVAplayer", 14f, theme.accent).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD })
        addView(LinearLayout(context).apply {
            setPadding(0, dp(12), 0, dp(8))
            repeat(2) {
                addView(View(context).apply { background = rounded(theme.card, 8) },
                    LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
        })
        repeat(3) {
            addView(LinearLayout(context).apply {
                addView(View(context).apply { background = rounded(theme.card, 6) }, LinearLayout.LayoutParams(dp(64), dp(40)))
                addView(View(context).apply { background = rounded(theme.accent and 0x55FFFFFF, 4) },
                    LinearLayout.LayoutParams(0, dp(8), 1f).apply { setMargins(dp(8), dp(6), dp(30), 0) })
            }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) })
        }
        addView(View(context), LinearLayout.LayoutParams(-1, 0, 1f))
        addView(View(context).apply { setBackgroundColor(theme.card) }, LinearLayout.LayoutParams(-1, dp(36)))
    }

    private fun open(theme: AppTheme) {
        val wallet = Wallet(this)
        val owned = theme.price == 0 || wallet.owns(theme.id)
        val dialog = Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen)
        val screen = FrameLayout(this).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        val width = resources.displayMetrics.widthPixels * 62 / 100
        screen.addView(rounded(mock(theme), 20), FrameLayout.LayoutParams(width, width * 19 / 9, Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = dp(70) })
        screen.addView(iconButton(R.drawable.ic_back, "Back") { dialog.dismiss() },
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.START).apply { setMargins(dp(8), dp(24), 0, 0) })
        screen.addView(label(if (owned) "Use" else "Kharido (${theme.price} coins)", 17f, android.graphics.Color.BLACK).apply {
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = rounded(ACCENT, 26)
            setOnClickListener {
                if (owned || wallet.buyTheme(theme.id, theme.price)) {
                    Themes.apply(this@ThemesActivity, theme)
                    dialog.dismiss()
                    build()
                } else message("Coins kam hain. Coins screen par ad dekh kar coins lo.")
            }
        }, FrameLayout.LayoutParams(-1, dp(52), Gravity.BOTTOM).apply { setMargins(dp(40), 0, dp(40), dp(28)) })
        dialog.setContentView(screen)
        dialog.show()
    }
}
