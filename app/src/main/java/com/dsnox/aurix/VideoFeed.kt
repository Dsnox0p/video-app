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
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

sealed class Item {
    /** Any custom block such as the history strip or the tabs. */
    class Block(val make: () -> View) : Item()
    class Month(val name: String) : Item()
    class Folder(val name: String, val count: Int) : Item()
    class Clip(val video: Video, val resume: Long) : Item()
    /** A big 300x250 ad between videos; the number says which slot it is so its view can be kept. */
    class Ad(val slot: Int) : Item()
}

/** Thumbnail with the duration in a corner and a progress line for partly watched videos. */
fun Context.thumbnail(video: Video, resume: Long, width: Int, height: Int) = FrameLayout(this).apply {
    background = rounded(Color.parseColor("#29292D"), 10)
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

    /** While several videos are being picked, a tap ticks a video and each row shows a tick box. */
    var selecting = false
    var selected: Set<String> = emptySet()
    var pick: (Video) -> Unit = {}

    private val adViews = HashMap<Int, FrameLayout>()

    fun submit(list: List<Item>) {
        items = withAds(list)
        notifyDataSetChanged()
    }

    /** One big ad after the 3rd video, then one after every 8 more, at most 5 in a list. */
    private fun withAds(list: List<Item>): List<Item> {
        val out = ArrayList<Item>(list.size + 5)
        var clips = 0
        var slot = 0
        for (item in list) {
            out += item
            if (item is Item.Clip) {
                clips++
                if (slot < 5 && (clips == 3 || (clips > 3 && (clips - 3) % 8 == 0))) out += Item.Ad(slot++)
            }
        }
        return out
    }

    /** The same ad view is used each time its row comes back on screen, so scrolling does not reload it. */
    private fun adRow(c: Context, slot: Int): View {
        val activity = c as? android.app.Activity ?: return View(c)
        val frame = adViews.getOrPut(slot) {
            FrameLayout(c).apply {
                setPadding(0, c.dp(8), 0, c.dp(8))
                Ads.banner(activity, this, AdSize.MEDIUM_RECTANGLE)
            }
        }
        (frame.parent as? ViewGroup)?.removeView(frame)
        return frame
    }

    fun destroyAds() {
        adViews.values.forEach { (it.getChildAt(0) as? AdView)?.destroy() }
        adViews.clear()
    }

    /** Out of 6 columns: folders sit three to a row, grid videos two. */
    fun span(position: Int) = when {
        items[position] is Item.Folder -> 2
        grid && items[position] is Item.Clip -> 3
        else -> 6
    }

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
            is Item.Folder -> folderTile(c, item)
            is Item.Clip -> if (grid) card(c, item) else row(c, item)
            is Item.Ad -> adRow(c, item.slot)
        })
    }

    private fun folderTile(c: Context, item: Item.Folder) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(c.dp(6), c.dp(14), c.dp(6), c.dp(10))
        addView(ImageView(c).apply { setImageResource(R.drawable.ic_folder) },
            LinearLayout.LayoutParams(c.dp(84), c.dp(68)))
        addView(c.label(item.name, 14f).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, c.dp(8), 0, 0)
        })
        addView(c.label("${item.count} videos", 12f, MUTED).apply { gravity = Gravity.CENTER })
        setOnClickListener { folder(item.name) }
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
        gravity = Gravity.CENTER_VERTICAL
        setPadding(c.dp(12), c.dp(7), c.dp(4), c.dp(7))
        if (selecting) addView(c.checkBox(item.video.uri.toString() in selected, 26).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = c.dp(12)
            contentDescription = "Select ${item.video.name}"
        })
        addView(c.thumbnail(item.video, item.resume, c.dp(148), c.dp(88)))
        addView(texts(c, item.video).apply { setPadding(c.dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(if (selecting) View(c) else dots(c, item.video), LinearLayout.LayoutParams(c.dp(36), c.dp(88)))
        setOnClickListener { if (selecting) pick(item.video) else open(item.video) }
        setOnLongClickListener { pick(item.video); true }
    }

    private fun card(c: Context, item: Item.Clip) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(c.dp(8), c.dp(6), c.dp(8), c.dp(6))
        addView(c.thumbnail(item.video, item.resume, -1, c.dp(104)).apply {
            if (selecting) addView(c.checkBox(item.video.uri.toString() in selected, 24),
                FrameLayout.LayoutParams(c.dp(24), c.dp(24), Gravity.TOP or Gravity.START).apply {
                    setMargins(c.dp(6), c.dp(6), 0, 0)
                })
        })
        addView(LinearLayout(c).apply {
            addView(texts(c, item.video), LinearLayout.LayoutParams(0, -2, 1f))
            addView(if (selecting) View(c) else dots(c, item.video), LinearLayout.LayoutParams(c.dp(28), c.dp(48)))
        })
        setOnClickListener { if (selecting) pick(item.video) else open(item.video) }
        setOnLongClickListener { pick(item.video); true }
    }
}
