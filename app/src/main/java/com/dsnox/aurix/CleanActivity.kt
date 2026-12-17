package com.dsnox.aurix

import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import java.io.File

/** Frees space: this app's cache, plus the biggest videos for the user to review. */
class CleanActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()
    private lateinit var files: FileActions

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        files = FileActions(this) { model.load() }
        model.videos.observe(this) { build() }
        build()
        model.load()
    }

    private fun size(dir: File) = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private fun build() {
        @Suppress("DEPRECATION")
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        val used = 100 - (stat.availableBytes * 100 / stat.totalBytes.coerceAtLeast(1))
        val content = column()
        content.addView(title("Clean"))
        content.addView(note("Storage $used% bhara hai, ${Logic.size(stat.availableBytes)} khali"))
        content.addView(button("Nova Player ka cache saaf karo (${Logic.size(size(cacheDir))})") {
            coil.Coil.imageLoader(this).memoryCache?.clear()
            cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            build()
        })
        content.addView(button("Recycle bin kholo") { startActivity(Intent(this, TrashActivity::class.java)) })
        content.addView(note("Sabse bade videos (dabao to delete, share ya info). Android dusre apps ka cache " +
            "saaf karne ki ijazat nahi deta."))
        model.videos.value.orEmpty().sortedByDescending { it.size }.take(20).forEach { v ->
            content.addView(button("${v.name}\n${Logic.size(v.size)}  •  ${v.folder}") { files.menu(v) })
        }
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }
}
