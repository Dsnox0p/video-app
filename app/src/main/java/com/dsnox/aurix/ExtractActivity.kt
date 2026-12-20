package com.dsnox.aurix

import android.app.AlertDialog
import android.os.Bundle
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import kotlin.concurrent.thread

class ExtractActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()
    private var busy = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val adapter = RowAdapter({ row -> row.video?.let { extract(it) } }, { extract(it) })
        val list = androidx.recyclerview.widget.RecyclerView(this).apply {
            layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context)
            this.adapter = adapter
        }
        val head = column()
        head.addView(title("Extract audio"))
        head.addView(note("Tap a video. Its sound is saved as an M4A file in Music/NovaPlayer. " +
            "If videos do not show here, allow permission in the Video tab first."))
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(head)
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        model.videos.observe(this) { videos ->
            adapter.submit(videos.sortedByDescending { it.added }.take(300).map {
                Row(it.name, "${Logic.time(it.duration)}  \u2022  ${Logic.size(it.size)}", it, null)
            })
        }
        model.load()
    }

    private fun extract(video: Video) {
        if (busy) return
        busy = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dialog = AlertDialog.Builder(this).setMessage(I18n.tr("Extracting audio…")).setCancelable(false).show()
        val app = applicationContext
        thread {
            val result = runCatching { AudioExtractor.extract(app, video.uri, video.name.substringBeforeLast('.')) }
            runOnUiThread {
                busy = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (isDestroyed) return@runOnUiThread
                dialog.dismiss()
                message(result.fold({ "Save ho gaya: $it" }, { "Nahi ho paaya: ${it.message}" }))
            }
        }
    }
}
