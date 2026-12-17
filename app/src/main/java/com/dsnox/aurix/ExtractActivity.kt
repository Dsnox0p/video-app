package com.dsnox.aurix

import android.app.AlertDialog
import android.os.Bundle
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import kotlin.concurrent.thread

class ExtractActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()
    private var busy = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val content = column()
        content.addView(title("Audio nikalo"))
        content.addView(note("Video dabao. Uski awaaz M4A file banke Music/NovaPlayer mein save hogi. " +
            "Videos yahan na dikhein to pehle Video tab mein permission do."))
        content.addView(list)
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
        model.videos.observe(this) { videos ->
            list.removeAllViews()
            videos.sortedByDescending { it.added }.take(200).forEach { v ->
                list.addView(button("${v.name}\n${Logic.time(v.duration)}") { extract(v) })
            }
        }
        model.load()
    }

    private fun extract(video: Video) {
        if (busy) return
        busy = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dialog = AlertDialog.Builder(this).setMessage("Audio nikal raha hai…").setCancelable(false).show()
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
