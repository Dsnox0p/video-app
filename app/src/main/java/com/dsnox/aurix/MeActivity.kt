package com.dsnox.aurix

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity

class MeActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        build()
    }

    private inline fun <reified T> go() = startActivity(Intent(this, T::class.java))

    private fun build() {
        val wallet = Wallet(this)
        val content = column()

        val coins = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#5B4BE0"), Color.parseColor("#9A3CF0"))).apply {
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(8), dp(20), dp(8), dp(20))
        }
        val left = wallet.adFreeLeft()
        listOf("${wallet.balance()}\nMere coins", "🪙\nCoin kamao",
            if (left > 0) "${Logic.time(left)}\nAd-free baaki" else "🚫\nAd-free lo").forEach { text ->
            coins.addView(label(text, 15f).apply {
                gravity = Gravity.CENTER
                setOnClickListener { go<CoinsActivity>() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.addView(coins, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(8), 0, dp(12)) })

        val tiles = listOf<Pair<String, () -> Unit>>(
            "🎧\nAudio nikalo" to { go<ExtractActivity>() },
            "🔒\nPrivacy Vault" to { go<VaultActivity>() },
            "📁\nFile manager" to { go<FilesActivity>() },
            "👕\nTheme" to { go<ThemesActivity>() },
            "🕘\nHistory" to { go<HistoryActivity>() },
            "🧹\nClean" to { go<CleanActivity>() },
        )
        tiles.chunked(3).forEach { group ->
            val row = LinearLayout(this)
            group.forEach { (text, click) ->
                row.addView(label(text, 13f).apply {
                    gravity = Gravity.CENTER
                    minHeight = dp(84)
                    setLineSpacing(dp(4).toFloat(), 1f)
                    setOnClickListener { click() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            content.addView(row)
        }

        content.addView(button("⚙  Settings") { go<SettingsActivity>() })
        content.addView(button("♻  Recycle bin") { go<TrashActivity>() })
        content.addView(button("↗  App share karo") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "Aurix Player: https://github.com/Dsnox0p/video-app/releases")
            startActivity(Intent.createChooser(send, "Share"))
        })
        content.addView(button("❓  Help") {
            AlertDialog.Builder(this).setTitle("Help").setMessage(
                "Video screen par swipe: aage-peeche.\nBaayi taraf upar-neeche: brightness.\nDaayi taraf: volume.\n" +
                    "Double tap: 10 second. Dabaye rakho: tez speed. Do ungli: zoom.\n\nVideo ko chhupane ke liye ⋮ → Vault mein bhejo.")
                .setPositiveButton("OK", null).show()
        })

        val ad = FrameLayout(this)
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ad)
            addView(bottomBar(3))
        })
        Ads.banner(this, ad)
    }
}
