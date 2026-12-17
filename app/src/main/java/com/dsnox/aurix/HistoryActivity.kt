package com.dsnox.aurix

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HistoryActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val store = Store(this)
        val files = FileActions(this) { model.load() }
        val adapter = RowAdapter({ row ->
            row.video?.let {
                PlayQueue.videos = listOf(it)
                startActivity(Intent(this, PlayerActivity::class.java).setData(it.uri))
            }
        }, files::menu)
        val status = note("")
        fun render() {
            val history = store.history()
            val rows = model.videos.value.orEmpty().filter { it.uri.toString() in history }
                .sortedByDescending { history[it.uri.toString()] }
                .map { Row(it.name, "${Logic.time(it.duration)}  •  ${Logic.size(it.size)}", it, null) }
            adapter.submit(rows)
            status.text = if (rows.isEmpty()) "Koi history nahi" else "${rows.size} videos"
        }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(title("History"))
            addView(button("History saaf karo") { store.clearHistory(); render() })
            addView(status)
            addView(RecyclerView(context).apply {
                layoutManager = LinearLayoutManager(context)
                this.adapter = adapter
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        model.videos.observe(this) { render() }
        model.load()
    }
}
