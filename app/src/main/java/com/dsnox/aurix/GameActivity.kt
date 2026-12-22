package com.dsnox.aurix

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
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
    private val thumbs = HashMap<String, android.graphics.Bitmap?>()

    private fun gradient(game: Game, radius: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, game.colors)
        .apply { cornerRadius = dp(radius).toFloat() }

    private fun open(game: Game) =
        startActivity(Intent(this, GamePlayActivity::class.java).putExtra("id", game.id))

    private fun play(label: String, game: Game) = label(label, 12f, game.colors[1]).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(Color.WHITE, 15)
    }

    /** The game's picture (a gameplay poster stored with the app), rounded; a colour gradient if it is missing. */
    private fun picture(game: Game, radius: Int): View {
        val bitmap = thumbs.getOrPut(game.id) {
            try {
                assets.open("games/thumbs/${game.id}.jpg").use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) { null }
        }
        val view = ImageView(this)
        if (bitmap != null) {
            view.setImageBitmap(bitmap)
            view.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            view.background = gradient(game, radius)
        }
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) = outline.setRoundRect(0, 0, v.width, v.height, dp(radius).toFloat())
        }
        view.clipToOutline = true
        return view
    }

    /** A card with the game's picture, its name and a PLAY button. */
    private fun card(game: Game, width: Int, height: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(picture(game, 14), LinearLayout.LayoutParams(-1, 0, 1f))
        addView(label(game.name, 13f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), dp(7), 0, dp(1)) })
        addView(label(game.category, 11f, Color.parseColor("#8A97A6")),
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), 0, 0, dp(2)) })
        contentDescription = game.name
        setOnClickListener { open(game) }
        layoutParams = LinearLayout.LayoutParams(dp(width), dp(height)).apply { marginEnd = dp(12) }
    }

    /** A small picture with the name below. */
    private fun tile(game: Game) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(picture(game, 12), LinearLayout.LayoutParams(dp(112), dp(84)))
        addView(label(game.name, 12f, Color.parseColor("#D0D0D5")).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(dp(112), -2).apply { topMargin = dp(6) })
        contentDescription = game.name
        setOnClickListener { open(game) }
        layoutParams = LinearLayout.LayoutParams(dp(116), -2).apply { marginEnd = dp(8) }
    }

    private fun section(title: String, items: List<Game>, big: Boolean = false, wide: Boolean = false) {
        if (items.isEmpty()) return
        content.addView(label(title, 19f).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(22), dp(16), dp(10))
        })
        val row = LinearLayout(this).apply { setPadding(dp(16), 0, dp(6), 0) }
        items.forEach { row.addView(if (wide) card(it, 170, 166) else if (big) card(it, 150, 150) else tile(it)) }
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
        section("Popular", Games.recommended, wide = true)
        section("New Games", Games.newOnes, big = true)
        // A big ad between the rows.
        (adHolder?.getChildAt(0) as? com.google.android.gms.ads.AdView)?.destroy()
        val ad = FrameLayout(this)
        adHolder = ad
        content.addView(ad, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18); gravity = Gravity.CENTER_HORIZONTAL })
        ad.post { Ads.banner(this, ad) }
        section("Arcade", Games.inCategory("Arcade"))
        section("Puzzle", Games.inCategory("Puzzle"))
        section("Classic", Games.inCategory("Classic"))
        section("Casual", Games.inCategory("Casual"))
        content.addView(label("${Games.all.size} games, free to play, no internet needed", 12f, Color.parseColor("#8A97A6")).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(6))
        })

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        if (!Prefs(this).on("games")) {
            page.addView(note("Games are off. Turn them on in Me → Settings."), LinearLayout.LayoutParams(-1, 0, 1f))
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
