package com.dsnox.aurix

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.request.videoFrameMillis

val ACCENT get() = Themes.current.accent
val CARD get() = Themes.current.card
val MUTED = Color.parseColor("#9E9EA4")

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.label(text: String, sp: Float = 14f, color: Int = Color.WHITE) = TextView(this).apply {
    this.text = I18n.tr(text)
    textSize = sp
    setTextColor(color)
}

class Row(val title: String, val subtitle: String, val video: Video?, val folder: String?)

class RowAdapter(
    private val open: (Row) -> Unit,
    private val menu: (Video) -> Unit,
) : RecyclerView.Adapter<RowAdapter.Holder>() {
    private var rows = listOf<Row>()

    fun submit(list: List<Row>) {
        rows = list
        notifyDataSetChanged()
    }

    class Holder(val root: LinearLayout, val thumb: ImageView, val title: TextView,
                 val sub: TextView, val more: TextView) : RecyclerView.ViewHolder(root)

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
        val c = parent.context
        val root = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = c.rounded(CARD, 14)
            setPadding(c.dp(8), c.dp(8), c.dp(4), c.dp(8))
            layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(c.dp(10), c.dp(5), c.dp(10), c.dp(5)) }
        }
        val thumb = ImageView(c).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = c.rounded(Color.parseColor("#29292D"), 10)
            clipToOutline = true
        }
        val title = c.label("", 15f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        val sub = c.label("", 12f, MUTED)
        val texts = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(12), 0, c.dp(4), 0)
            addView(title)
            addView(sub)
        }
        val more = c.label("⋮", 22f, MUTED).apply {
            gravity = Gravity.CENTER
            contentDescription = "Options"
        }
        root.addView(thumb, LinearLayout.LayoutParams(c.dp(112), c.dp(68)))
        root.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(more, LinearLayout.LayoutParams(c.dp(40), c.dp(48)))
        return Holder(root, thumb, title, sub, more)
    }

    override fun onBindViewHolder(h: Holder, position: Int) {
        val row = rows[position]
        h.title.text = row.title
        h.sub.text = row.subtitle
        val video = row.video
        h.more.visibility = if (video == null) ViewGroup.GONE else ViewGroup.VISIBLE
        h.more.setOnClickListener { video?.let(menu) }
        if (video == null) {
            h.thumb.load(null as String?)
            h.thumb.scaleType = ImageView.ScaleType.CENTER
            h.thumb.setImageResource(android.R.drawable.ic_menu_slideshow)
        } else {
            h.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
            h.thumb.load(video.uri) { videoFrameMillis(1000) }
        }
        h.root.setOnClickListener { open(row) }
    }
}

/** A tab title; the selected one has a green line under the text. */
fun Context.tabLabel(text: String, selected: Boolean, sp: Float = 17f) = label(text, sp, if (selected) ACCENT else Color.WHITE).apply {
    typeface = android.graphics.Typeface.DEFAULT_BOLD
    maxLines = 1
    gravity = Gravity.CENTER
    setPadding(dp(12), dp(10), dp(12), dp(10))
    if (selected) background = android.graphics.drawable.LayerDrawable(
        arrayOf<android.graphics.drawable.Drawable>(android.graphics.drawable.ColorDrawable(ACCENT))).apply {
        setLayerGravity(0, Gravity.BOTTOM)
        setLayerHeight(0, dp(3))
    }
}

/** Square tick box used while several items are selected. */
fun Context.checkBox(on: Boolean, size: Int = 24) = TextView(this).apply {
    gravity = Gravity.CENTER
    if (on) {
        text = "\u2713"
        textSize = 15f
        setTextColor(Color.BLACK)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(ACCENT, 6)
    } else {
        background = GradientDrawable().apply {
            setStroke(dp(2), Color.parseColor("#B0B0B5"))
            cornerRadius = dp(6).toFloat()
        }
    }
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}
