package com.dsnox.aurix

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Rewards: a big coin balance, watch an ad for coins, or spend coins on ad-free time. */
class CoinsActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            val left = Wallet(this@CoinsActivity).adFreeLeft()
            timer?.text = if (left > 0) "Ad-free is on  •  ${Logic.time(left)} left" else "Ad-free is off"
            timer?.setTextColor(if (left > 0) Color.parseColor("#2A1B00") else Color.parseColor("#7A5B1E"))
            handler.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        build()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun action(icon: Int, title: String, sub: String, primary: Boolean, click: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(ACCENT, Color.parseColor("#1FA855"))).apply { cornerRadius = dp(18).toFloat() }
        else GradientDrawable().apply {
            setColor(CARD)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        val ink = if (primary) Color.parseColor("#06210F") else Color.WHITE
        addView(ImageView(context).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(ink)
        }, LinearLayout.LayoutParams(dp(32), dp(32)))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(8), 0)
            addView(context.label(title, 18f, ink).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD })
            addView(context.label(sub, 13f, if (primary) Color.parseColor("#14502B") else MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(context.label("›", 28f, ink))
        setOnClickListener { click() }
    }

    private fun build() {
        val wallet = Wallet(this)
        val content = column()
        content.addView(title("Rewards"))
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(28), dp(16), dp(22))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FFD978"), Color.parseColor("#F29A2E"))).apply { cornerRadius = dp(24).toFloat() }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_coin)
                imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#2A1B00"))
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(context.label("${wallet.balance()}", 56f, Color.parseColor("#2A1B00")).apply {
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            })
            addView(context.label("Your coins", 14f, Color.parseColor("#6B4A10")).apply { gravity = Gravity.CENTER })
            timer = context.label("", 13f, Color.parseColor("#7A5B1E")).apply {
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = rounded(Color.parseColor("#33FFFFFF"), 14)
            }
            addView(timer, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(8), 0, dp(18)) })
        content.addView(action(R.drawable.ic_play, "Watch an ad", "Earn ${Config.REWARD_COINS} coins", true) {
            Ads.watchForCoins(this) { build() }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        content.addView(action(R.drawable.ic_noads, "${Config.AD_FREE_MINUTES} minutes ad-free",
            "${Config.AD_FREE_PRICE} coins", false) {
            if (wallet.buyAdFree()) build() else message("Not enough coins")
        })
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }
}
