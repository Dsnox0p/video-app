package com.dsnox.aurix

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.request.videoFrameMillis

sealed class Item {
    /** Any custom block such as the history strip or the tabs. */
    class Block(val make: () -> View) : Item()
    class Month(val name: String) : Item()
    class Folder(val name: String, val count: Int) : Item()
    class Clip(val video: Video, val resume: Long) : Item()
}

/** Thumbnail with the duration in a corner and a progress line for partly watched videos. */
fun Context.thumbnail(video: Video, resume: Long, width: Int, height: Int) = FrameLayout(this).apply {
    background = rounded(Color.parseColor("#2A2348"), 10)
    clipToOutline = true
    addView(ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        load(video.uri) { videoFrameMillis(1000) }
    }, FrameLayout.LayoutParams(-1, -1))
    addView(label(Logic.time(video.duration), 11f).apply {
        setPadding(dp(5), dp(1), dp(5), dp(1))
        background = rounded(Color.parseColor("#B3000000"), 5)
    }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(5), dp(7)) })
    if (resume > 0 && video.duration > 0) {
        val done = (resume.toFloat() / video.duration).coerceIn(0f, 1f)
        addView(LinearLayout(context).apply {
            setBackgroundColor(Color.parseColor("#66FFFFFF"))
            weightSum = 1f
            addView(View(context).apply { setBackgroundColor(ACCENT) }, LinearLayout.LayoutParams(0, -1, done))
        }, FrameLayout.LayoutParams(-1, dp(3), Gravity.BOTTOM))
    }
    layoutParams = LinearLayout.LayoutParams(width, height)
}

class FeedAdapter(
    private val open: (Video) -> Unit,
    private val menu: (Video) -> Unit,
    private val folder: (String) -> Unit,
) : RecyclerView.Adapter<FeedAdapter.Holder>() {
    private var items = listOf<Item>()
    var grid = false
    var showNames = true

    fun submit(list: List<Item>) {
        items = list
        notifyDataSetChanged()
    }

    fun span(position: Int) = if (grid && items[position] is Item.Clip) 1 else 2

    class Holder(val box: FrameLayout) : RecyclerView.ViewHolder(box)

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Holder(FrameLayout(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(-1, -2)
    })

    override fun onBindViewHolder(h: Holder, position: Int) {
        val c = h.box.context
        h.box.removeAllViews()
        h.box.addView(when (val item = items[position]) {
            is Item.Block -> item.make()
            is Item.Month -> c.label(item.name, 17f).apply { setPadding(c.dp(16), c.dp(12), 0, c.dp(4)) }
            is Item.Folder -> c.label("📁  ${item.name}\n${item.count} videos", 15f).apply {
                setPadding(c.dp(16), c.dp(14), c.dp(16), c.dp(14))
                background = c.rounded(CARD, 14)
                setOnClickListener { folder(item.name) }
                layoutParams = FrameLayout.LayoutParams(-1, -2).apply { setMargins(c.dp(10), c.dp(5), c.dp(10), c.dp(5)) }
            }
            is Item.Clip -> if (grid) card(c, item) else row(c, item)
        })
    }

    private fun details(v: Video) =
        listOf(Logic.resolution(v.width, v.height), Logic.size(v.size)).filter { it.isNotEmpty() }.joinToString("  |  ")

    private fun dots(c: Context, v: Video) = c.label("⋮", 22f, MUTED).apply {
        gravity = Gravity.CENTER
        contentDescription = "Options"
        setOnClickListener { menu(v) }
    }

    private fun texts(c: Context, v: Video) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        if (showNames) addView(c.label(v.name, 15f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        addView(c.label(details(v), 12f, MUTED))
        addView(c.label(v.folder, 11f, ACCENT).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
    }

    private fun row(c: Context, item: Item.Clip) = LinearLayout(c).apply {
        setPadding(c.dp(12), c.dp(7), c.dp(4), c.dp(7))
        addView(c.thumbnail(item.video, item.resume, c.dp(148), c.dp(88)))
        addView(texts(c, item.video).apply { setPadding(c.dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(dots(c, item.video), LinearLayout.LayoutParams(c.dp(36), c.dp(88)))
        setOnClickListener { open(item.video) }
    }

    private fun card(c: Context, item: Item.Clip) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(c.dp(8), c.dp(6), c.dp(8), c.dp(6))
        addView(c.thumbnail(item.video, item.resume, -1, c.dp(104)))
        addView(LinearLayout(c).apply {
            addView(texts(c, item.video), LinearLayout.LayoutParams(0, -2, 1f))
            addView(dots(c, item.video), LinearLayout.LayoutParams(c.dp(28), c.dp(48)))
        })
        setOnClickListener { open(item.video) }
    }
}
