package com.dsnox.aurix

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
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
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FFD978"), Color.parseColor("#F29A2E"))).apply {
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(8), dp(22), dp(8), dp(22))
        }
        val ink = Color.parseColor("#3A2400")
        val left = wallet.adFreeLeft()
        listOf("${wallet.balance()}" to "My coin ▸", "+${Config.REWARD_COINS}" to "Get coin ▸",
            (if (left > 0) Logic.time(left) else "AD✕") to (if (left > 0) "Ad-free baaki" else "Ad-free ▸"),
        ).forEach { (big, small) ->
            coins.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(context.label(big, 24f, ink).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
                addView(context.label(small, 13f, ink).apply { gravity = Gravity.CENTER })
                setOnClickListener { go<CoinsActivity>() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.addView(coins, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) })

        val gold = Color.parseColor("#F2C14E")
        content.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#2A2012"), Color.parseColor("#1B1A18"))).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#80F2C14E"))
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_crown) }, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(8), 0)
                addView(context.label("Invite Friends", 17f, gold).apply { typeface = Typeface.DEFAULT_BOLD })
                addView(context.label("Get up to 1 year free VIP (no ads)", 13f, Color.parseColor("#D9C79A")))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(context.label("\u203A", 26f, gold))
            setOnClickListener { go<InviteActivity>() }
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), 0, dp(4), dp(8)) })

        val tiles = listOf<Triple<String, Int, () -> Unit>>(
            Triple("MP3 Converter", R.drawable.ic_audio) { go<ExtractActivity>() },
            Triple("Privacy", R.drawable.ic_vault) { go<VaultActivity>() },
            Triple("Media Manage", R.drawable.ic_files) { go<FilesActivity>() },
            Triple("Theme", R.drawable.ic_theme) { go<ThemesActivity>() },
            Triple("History", R.drawable.ic_history) { go<HistoryActivity>() },
            Triple("Clean", R.drawable.ic_clean) { go<CleanActivity>() },
        )
        tiles.chunked(3).forEach { group ->
            val row = LinearLayout(this)
            group.forEach { (text, icon, click) ->
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(16), 0, dp(16))
                    addView(ImageView(context).apply { setImageResource(icon) },
                        LinearLayout.LayoutParams(dp(36), dp(36)))
                    addView(context.label(text, 13f).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
                    setOnClickListener { click() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            content.addView(row)
        }
        content.addView(View(this).apply { setBackgroundColor(CARD) },
            LinearLayout.LayoutParams(-1, dp(8)).apply { setMargins(0, dp(6), 0, dp(6)) })

        fun entry(text: String, icon: Int, click: () -> Unit) {
            content.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(8), 0, dp(8), 0)
                addView(ImageView(context).apply { setImageResource(icon) }, LinearLayout.LayoutParams(dp(26), dp(26)))
                addView(context.label(text, 16f).apply { setPadding(dp(20), 0, 0, 0) })
                setOnClickListener { click() }
            })
            content.addView(View(this).apply { setBackgroundColor(CARD) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(54) })
        }
        entry("Settings", R.drawable.ic_settings) { go<SettingsActivity>() }
        entry("Recycle Bin", R.drawable.ic_trash) { go<TrashActivity>() }
        entry("App share karo", R.drawable.ic_share) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "Nova Player: https://github.com/Dsnox0p/video-app/releases")
            startActivity(Intent.createChooser(send, "Share"))
        }
        entry("Help", R.drawable.ic_help) {
            AlertDialog.Builder(this).setTitle("Help").setMessage(
                "Video screen par swipe: aage-peeche.\nBaayi taraf upar-neeche: brightness.\nDaayi taraf: volume.\n" +
                    "Double tap: 10 second. Dabaye rakho: tez speed. Do ungli: zoom.\n\nVideo ko chhupane ke liye ⋮ → Vault mein bhejo.")
                .setPositiveButton("OK", null).show()
        }
        entry("About Us", R.drawable.ic_info) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "about"))
        }

        val ad = FrameLayout(this)
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ad)
            addView(bottomBar(3))
        })
        Ads.banner(this, ad, com.google.android.gms.ads.AdSize.MEDIUM_RECTANGLE)
    }
}
