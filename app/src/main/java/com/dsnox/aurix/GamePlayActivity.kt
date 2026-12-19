package com.dsnox.aurix

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import com.google.android.gms.ads.AdSize

/**
 * Runs one game from the app's own files. The page cannot reach the internet or any other file,
 * and the only thing it can call is the score bridge below.
 */
class GamePlayActivity : ComponentActivity() {
    private var web: WebView? = null
    private var rounds = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val game = Games.find(intent.getStringExtra("id")) ?: return finish()
        Games.played(this, game)
        val view = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1117"))
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false // assets still load; no other file can
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.setSupportZoom(false)
            settings.domStorageEnabled = true
            isLongClickable = false
            setOnLongClickListener { true }
            overScrollMode = View.OVER_SCROLL_NEVER
            addJavascriptInterface(Bridge(), "NovaGame")
            webViewClient = object : WebViewClient() {
                private fun ours(url: String) = url.startsWith(PREFIX)
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !ours(r.url.toString())
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                    if (ours(r.url.toString())) null else WebResourceResponse("text/plain", "utf-8", null)
            }
            loadUrl("$PREFIX${game.id}.html")
        }
        web = view

        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("\u2715", 20f).apply {
                gravity = Gravity.CENTER
                contentDescription = "Close"
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(dp(52), dp(48)))
            addView(label(game.name, 18f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label("\uD83C\uDF81 +${Config.REWARD_COINS}", 14f, Color.parseColor("#3A2400")).apply {
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(Color.parseColor("#F2C14E"), 16)
                contentDescription = "Watch an ad for coins"
                setOnClickListener { Ads.watchForCoins(this@GamePlayActivity) {} }
            }, LinearLayout.LayoutParams(dp(74), dp(32)).apply { marginEnd = dp(12) })
        }
        val ad = FrameLayout(this)
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(bar)
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ad, LinearLayout.LayoutParams(-1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        })
        Ads.banner(this, ad, AdSize.LARGE_BANNER)
        Ads.warm(this)
    }

    /** What a game page may call: read its best score and report a finished round. */
    inner class Bridge {
        @JavascriptInterface
        fun best(id: String): Int = Games.best(applicationContext, id)

        @JavascriptInterface
        fun over(id: String, score: Int) {
            Games.saveBest(applicationContext, id, score.coerceIn(0, 1_000_000))
            runOnUiThread {
                rounds++
                Ads.gameDone = true
                // A full-screen ad after every second round, a moment after the result is on screen.
                if (rounds % 2 == 0) web?.postDelayed({ if (!isDestroyed) Ads.afterGame(this@GamePlayActivity) }, 1200)
            }
        }
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    private companion object {
        const val PREFIX = "file:///android_asset/games/"
    }
}
