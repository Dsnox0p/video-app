package com.dsnox.aurix

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.request.videoFrameMillis

class PickItem(val uri: Uri, val name: String, val sub: String)

/**
 * Full-screen list of the phone's videos or songs with a picture for each, tick boxes, select-all and one
 * button at the bottom. Used by the Privacy Folder to move several files in at once.
 */
fun Activity.showPicker(title: String, video: Boolean, items: List<PickItem>, action: String, done: (List<Uri>) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val picked = BooleanArray(items.size)
    val count = label("", 14f, MUTED)
    val doneButton = label(action, 16f, Color.BLACK).apply {
        gravity = Gravity.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        background = rounded(ACCENT, 24)
    }
    val all = label("All", 15f, ACCENT).apply { setPadding(dp(14), dp(10), dp(14), dp(10)) }
    lateinit var adapter: RecyclerView.Adapter<*>

    fun refresh() {
        val n = picked.count { it }
        count.text = if (n == 0) "Tap to choose" else "$n selected"
        doneButton.alpha = if (n == 0) 0.4f else 1f
        all.text = if (n == items.size) "None" else "All"
    }

    adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val c = parent.context
            val root = LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(c.dp(12), c.dp(6), c.dp(12), c.dp(6))
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            root.addView(ImageView(c).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = c.rounded(Color.parseColor("#29292D"), 10)
                clipToOutline = true
                tag = "thumb"
            }, LinearLayout.LayoutParams(c.dp(104), c.dp(64)))
            root.addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(c.dp(12), 0, c.dp(8), 0)
                addView(c.label("", 15f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; tag = "name" })
                addView(c.label("", 12f, MUTED).apply { tag = "sub" })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            root.addView(LinearLayout(c).apply { tag = "box" }, LinearLayout.LayoutParams(c.dp(30), c.dp(30)))
            return object : RecyclerView.ViewHolder(root) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val item = items[i]
            val v = h.itemView
            (v.findViewWithTag<TextView>("name")).text = item.name
            (v.findViewWithTag<TextView>("sub")).text = item.sub
            val thumb = v.findViewWithTag<ImageView>("thumb")
            if (video) thumb.load(item.uri) { videoFrameMillis(1000) }
            else {
                thumb.load(null as String?)
                thumb.scaleType = ImageView.ScaleType.CENTER
                thumb.setImageResource(R.drawable.ic_nav_music)
            }
            val box = v.findViewWithTag<LinearLayout>("box")
            box.removeAllViews()
            box.addView(v.context.checkBox(picked[i], 26))
            v.setOnClickListener {
                picked[i] = !picked[i]
                notifyItemChanged(i)
                refresh()
            }
        }
    }

    all.setOnClickListener {
        val on = picked.count { it } != items.size
        picked.fill(on)
        adapter.notifyDataSetChanged()
        refresh()
    }
    doneButton.setOnClickListener {
        val chosen = items.filterIndexed { i, _ -> picked[i] }.map { it.uri }
        if (chosen.isNotEmpty()) {
            dialog.dismiss()
            done(chosen)
        }
    }
    val list = RecyclerView(this).apply {
        layoutManager = LinearLayoutManager(context)
        this.adapter = adapter
    }
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        fitsSystemWindows = true
        setBackgroundColor(Themes.current.bg)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("\u2715", 20f).apply {
                setPadding(dp(16), dp(12), dp(16), dp(12))
                contentDescription = "Close"
                setOnClickListener { dialog.dismiss() }
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(title, 18f).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD })
                addView(count)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(all)
        })
        addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(doneButton, LinearLayout.LayoutParams(-1, dp(50)).apply { setMargins(dp(16), dp(8), dp(16), dp(14)) })
    })
    refresh()
    dialog.show()
}
