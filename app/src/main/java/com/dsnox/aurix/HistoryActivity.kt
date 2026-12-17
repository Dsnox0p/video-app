package com.dsnox.aurix

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val store = Store(this)
        val files = FileActions(this) { model.load() }
        val adapter = FeedAdapter({ video ->
            PlayQueue.videos = listOf(video)
            startActivity(Intent(this, PlayerActivity::class.java).setData(video.uri))
        }, files::menu) {}
        val status = note("")
        fun render() {
            val history = store.history()
            val day = SimpleDateFormat("dd MMM", Locale.getDefault())
            val items = mutableListOf<Item>()
            var last = ""
            model.videos.value.orEmpty().filter { it.uri.toString() in history }
                .sortedByDescending { history[it.uri.toString()] }
                .forEach { video ->
                    val date = day.format(Date(history.getValue(video.uri.toString())))
                    if (date != last) {
                        last = date
                        items += Item.Month(date)
                    }
                    items += Item.Clip(video, store.position(video.uri.toString()))
                }
            adapter.submit(items)
            status.text = if (items.isEmpty()) "Koi history nahi" else "No more video"
        }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(LinearLayout(context).apply {
                setPadding(dp(8), 0, dp(8), 0)
                addView(title("History"), LinearLayout.LayoutParams(0, -2, 1f))
                addView(iconButton(R.drawable.ic_trash, "Clear history") { store.clearHistory(); render() })
            })
            addView(RecyclerView(context).apply {
                layoutManager = LinearLayoutManager(context)
                this.adapter = adapter
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(status.apply { gravity = android.view.Gravity.CENTER })
        })
        model.videos.observe(this) { render() }
        model.load()
    }
}
