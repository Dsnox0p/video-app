package com.dsnox.aurix

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout

/** Bottom bar shared by the four main screens. */
fun Activity.bottomBar(current: Int) = LinearLayout(this).apply {
    setBackgroundColor(CARD)
    val tabs = listOf(
        Triple("VIDEO", R.drawable.ic_nav_video, MainActivity::class.java),
        Triple("MUSIC", R.drawable.ic_nav_music, MusicActivity::class.java),
        Triple("GAME", R.drawable.ic_nav_game, GameActivity::class.java),
        Triple("ME", R.drawable.ic_nav_me, MeActivity::class.java),
    )
    tabs.forEachIndexed { i, (name, icon, screen) ->
        val color = if (i == current) ACCENT else MUTED
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            contentDescription = name
            addView(ImageView(context).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(color)
            }, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(context.label(name, 11f, color).apply { gravity = Gravity.CENTER })
            setOnClickListener {
                if (i != current) {
                    startActivity(Intent(context, screen).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }
}
