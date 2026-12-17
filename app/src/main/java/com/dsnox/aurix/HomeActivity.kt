package com.dsnox.aurix

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity

class HomeActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        build()
        Ads.afterVideo(this)
    }

    private inline fun <reified T> go() = startActivity(Intent(this, T::class.java))

    private fun build() {
        val wallet = Wallet(this)
        val content = column()
        content.addView(title("Aurix Player"))
        content.addView(note("${wallet.balance()} coins" +
            wallet.adFreeLeft().let { if (it > 0) "  •  ad-free ${Logic.time(it)}" else "" }))

        val store = Store(this)
        val last = store.history().maxByOrNull { it.value }?.key
        if (last != null) {
            content.addView(button("▶  Aakhri video aage dekho") {
                PlayQueue.videos = emptyList()
                startActivity(Intent(this, PlayerActivity::class.java).setData(Uri.parse(last)))
            })
        }

        val tiles = listOf<Pair<String, () -> Unit>>(
            "🎬  Video" to { go<MainActivity>() },
            "🎵  Music" to { go<MusicActivity>() },
            "🔒  Private Vault" to { go<VaultActivity>() },
            "📁  File manager" to { go<FilesActivity>() },
            "🎨  Themes" to { go<ThemesActivity>() },
            "🪙  Coins aur ad-free" to { go<CoinsActivity>() },
            "🎮  Games" to { go<GameActivity>() },
            "⚙  Settings" to { go<SettingsActivity>() },
        )
        tiles.chunked(2).forEach { pair ->
            val row = LinearLayout(this)
            pair.forEach { (name, click) ->
                row.addView(button(name, click).apply { minHeight = dp(76) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            content.addView(row)
        }

        val ad = FrameLayout(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ad)
        }
        themed(root)
        Ads.banner(this, ad)
    }
}
