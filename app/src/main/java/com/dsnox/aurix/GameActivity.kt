package com.dsnox.aurix

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.google.android.gms.ads.AdSize

/** The Game tab: rows of small games to play offline, with ads in between. */
class GameActivity : ComponentActivity() {
    private lateinit var content: LinearLayout
    private var adHolder: FrameLayout? = null

    private fun gradient(game: Game, radius: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, game.colors)
        .apply { cornerRadius = dp(radius).toFloat() }

    private fun open(game: Game) =
        startActivity(Intent(this, GamePlayActivity::class.java).putExtra("id", game.id))

    private fun play(label: String, game: Game) = label(label, 12f, game.colors[1]).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(Color.WHITE, 15)
    }

    /** A big colourful card with a PLAY button. */
    private fun card(game: Game, width: Int, height: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = gradient(game, 18)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        addView(label(game.icon, if (width > 120) 46f else 38f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, 0, 1f))
        addView(label(game.name, 13f).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(2), 0, dp(6)) })
        addView(play("PLAY", game), LinearLayout.LayoutParams(-1, dp(28)))
        contentDescription = game.name
        setOnClickListener { open(game) }
        layoutParams = LinearLayout.LayoutParams(dp(width), dp(height)).apply { marginEnd = dp(10) }
    }

    /** A small icon with the name below. */
    private fun tile(game: Game) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(label(game.icon, 30f).apply { gravity = Gravity.CENTER; background = gradient(game, 16) },
            LinearLayout.LayoutParams(dp(68), dp(68)))
        addView(label(game.name, 12f, Color.parseColor("#D0D0D5")).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(dp(76), -2).apply { topMargin = dp(6) })
        contentDescription = game.name
        setOnClickListener { open(game) }
        layoutParams = LinearLayout.LayoutParams(dp(80), -2).apply { marginEnd = dp(6) }
    }

    private fun section(title: String, items: List<Game>, big: Boolean = false, wide: Boolean = false) {
        if (items.isEmpty()) return
        content.addView(label(title, 19f).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(22), dp(16), dp(10))
        })
        val row = LinearLayout(this).apply { setPadding(dp(16), 0, dp(6), 0) }
        items.forEach { row.addView(if (wide) card(it, 150, 150) else if (big) card(it, 108, 132) else tile(it)) }
        content.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    }

    private fun build() {
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(20)) }
        content.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(10), 0)
            addView(label("Games", 26f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_gift)
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = "Earn coins"
                setOnClickListener { startActivity(Intent(context, CoinsActivity::class.java)) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        section("Recently Played", Games.recent(this))
        section("Recommend", Games.recommended, big = true)
        section("New Games", Games.newOnes, wide = true)
        // A big ad between the rows.
        (adHolder?.getChildAt(0) as? com.google.android.gms.ads.AdView)?.destroy()
        val ad = FrameLayout(this)
        adHolder = ad
        content.addView(ad, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18); gravity = Gravity.CENTER_HORIZONTAL })
        ad.post { Ads.banner(this, ad, AdSize.MEDIUM_RECTANGLE) }
        section("Arcade", Games.inCategory("Arcade"))
        section("Puzzle", Games.inCategory("Puzzle"))
        section("Classic", Games.inCategory("Classic"))
        section("Casual", Games.inCategory("Casual"))

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        if (!Prefs(this).on("games")) {
            page.addView(note("Games band hain. Me → Settings se chalu karo."), LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            page.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(content) },
                LinearLayout.LayoutParams(-1, 0, 1f))
        }
        page.addView(bottomBar(2))
        themed(page)
    }

    override fun onResume() {
        super.onResume()
        build()
        Ads.afterGame(this)
    }
}
