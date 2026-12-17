package com.dsnox.aurix

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.text.DateFormat
import java.util.Date

class CoinsActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            val left = Wallet(this@CoinsActivity).adFreeLeft()
            timer?.text = if (left > 0) "Ad-free chalu: ${Logic.time(left)} baaki" else "Ad-free band hai"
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

    private fun build() {
        val wallet = Wallet(this)
        val content = column()
        content.addView(title("${wallet.balance()} coins"))
        timer = note("").also { content.addView(it) }
        content.addView(button("Ad dekho, ${Config.REWARD_COINS} coins pao") {
            Ads.watchForCoins(this) { build() }
        })
        content.addView(button("${Config.AD_FREE_MINUTES} minute ad-free (${Config.AD_FREE_PRICE} coins)") {
            if (wallet.buyAdFree()) build() else message("Coins kam hain")
        })
        content.addView(note("History"))
        val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        wallet.history().reversed().take(100).forEach {
            val sign = if (it.amount > 0) "+" else ""
            content.addView(note("$sign${it.amount}  ${it.note.replace("theme:", "Theme ")}  •  ${format.format(Date(it.time))}"))
        }
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }
}
